/*
 * Copyright (c) 2022-present Charles7c Authors. All Rights Reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package top.continew.admin.auth.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.adapter.NoMenuPolicyLockTargetResolver;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 认证策略写锁（锁后复核目标集合）切面测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AuthPolicyWriteLockWithRecheckAspectTest {

    private RefreshSessionStore refreshSessionStore;
    private ApplicationContext applicationContext;
    private TestResolver resolver;
    private TestRoleResolver roleResolver;
    private TestMenuResolver menuResolver;
    private MenuPolicyLockManager menuPolicyLockManager;
    private RolePolicyLockManager rolePolicyLockManager;
    private AuthPolicyWriteLockWithRecheckAspect aspect;
    private ProceedingJoinPoint joinPoint;
    private MethodSignature signature;
    private Object[] args;

    @BeforeEach
    void setUp() throws Exception {
        refreshSessionStore = mock(RefreshSessionStore.class);
        applicationContext = mock(ApplicationContext.class);
        resolver = mock(TestResolver.class);
        roleResolver = mock(TestRoleResolver.class);
        menuResolver = mock(TestMenuResolver.class);
        when(menuResolver.resolve(any())).thenReturn(List.of());
        NoMenuPolicyLockTargetResolver noMenuResolver = mock(NoMenuPolicyLockTargetResolver.class);
        when(noMenuResolver.resolve(any())).thenReturn(List.of());
        when(applicationContext.getBean(NoMenuPolicyLockTargetResolver.class))
            .thenReturn(noMenuResolver);
        when(applicationContext.getBean(TestResolver.class)).thenReturn(resolver);
        when(applicationContext.getBean(TestRoleResolver.class)).thenReturn(roleResolver);
        when(applicationContext.getBean(TestMenuResolver.class)).thenReturn(menuResolver);
        menuPolicyLockManager = mock(MenuPolicyLockManager.class);
        rolePolicyLockManager = mock(RolePolicyLockManager.class);
        aspect = new AuthPolicyWriteLockWithRecheckAspect(refreshSessionStore,
            applicationContext, menuPolicyLockManager, rolePolicyLockManager);
        joinPoint = mock(ProceedingJoinPoint.class);
        useTargetMethod("update");
        args = new Object[] {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(args);
    }

    private void useTargetMethod(String methodName) throws NoSuchMethodException {
        Method method = AnnotatedTarget.class.getMethod(methodName, Long.class, List.class);
        signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(method);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(new AnnotatedTarget());
    }

    @AfterEach
    void tearDown() {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRejectWhenTransactionIsActive() {
        TransactionSynchronizationManager.setActualTransactionActive(true);

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("认证策略变更必须在数据库事务外发起");
        verifyNoInteractions(refreshSessionStore);
    }

    @Test
    void shouldAcquireSortedAndReleaseReverseWhenProceedSucceeds() throws Throwable {
        AuthPolicyLock lock1 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock2 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock3 = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(lock1);
        when(refreshSessionStore.lockUserPolicy(2L)).thenReturn(lock2);
        when(refreshSessionStore.lockTenantPolicyWrite(5L)).thenReturn(lock3);
        List<AuthPolicyLockTarget> targets = Arrays.asList(AuthPolicyLockTarget.tenant(5L),
            AuthPolicyLockTarget.user(2L), null, AuthPolicyLockTarget.user(1L),
            AuthPolicyLockTarget.user(1L));
        when(resolver.resolve(args)).thenReturn(targets);
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(refreshSessionStore);
        lockOrder.verify(refreshSessionStore).lockUserPolicy(1L);
        lockOrder.verify(refreshSessionStore).lockUserPolicy(2L);
        lockOrder.verify(refreshSessionStore).lockTenantPolicyWrite(5L);
        InOrder releaseOrder = inOrder(lock3, lock2, lock1);
        releaseOrder.verify(lock3).close();
        releaseOrder.verify(lock2).close();
        releaseOrder.verify(lock1).close();
    }

    @Test
    void shouldReleaseLocksWhenProceedThrows() throws Throwable {
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(lock);
        when(resolver.resolve(args)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenThrow(new IllegalStateException("boom"));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("boom");
        verify(lock).close();
    }

    @Test
    void shouldReleaseAcquiredLocksWhenLaterLockFails() {
        AuthPolicyLock lock1 = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(lock1);
        when(refreshSessionStore.lockUserPolicy(2L))
            .thenThrow(new IllegalStateException("lock failed"));
        when(resolver.resolve(args)).thenReturn(
            List.of(AuthPolicyLockTarget.user(1L), AuthPolicyLockTarget.user(2L)));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("lock failed");
        verify(lock1).close();
    }

    @Test
    void shouldRetryWithFullTargetsWhenNewUserAppearsAfterLock() throws Throwable {
        AuthPolicyLock lock1 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock1Retry = mock(AuthPolicyLock.class);
        AuthPolicyLock lock2 = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(lock1, lock1Retry);
        when(refreshSessionStore.lockUserPolicy(2L)).thenReturn(lock2);
        AuthPolicyLockTarget user1 = AuthPolicyLockTarget.user(1L);
        AuthPolicyLockTarget user2 = AuthPolicyLockTarget.user(2L);
        when(resolver.resolve(args))
            .thenReturn(List.of(user1), List.of(user1, user2), List.of(user1, user2));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        verify(refreshSessionStore, times(2)).lockUserPolicy(1L);
        verify(refreshSessionStore).lockUserPolicy(2L);
        InOrder order = inOrder(resolver, refreshSessionStore, joinPoint, lock1, lock2,
            lock1Retry);
        order.verify(resolver).resolve(args);
        order.verify(refreshSessionStore).lockUserPolicy(1L);
        order.verify(resolver).resolve(args);
        order.verify(lock1).close();
        order.verify(refreshSessionStore).lockUserPolicy(1L);
        order.verify(refreshSessionStore).lockUserPolicy(2L);
        order.verify(resolver).resolve(args);
        order.verify(joinPoint).proceed();
        order.verify(lock2).close();
        order.verify(lock1Retry).close();
        verifyNoInteractions(rolePolicyLockManager);
    }

    @Test
    void shouldReleaseAndRetryWhenLockedContextRejectsNewTarget() throws Throwable {
        AuthPolicyLock lock1 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock1Retry = mock(AuthPolicyLock.class);
        AuthPolicyLock lock2 = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(lock1, lock1Retry);
        when(refreshSessionStore.lockUserPolicy(2L)).thenReturn(lock2);
        AuthPolicyLockTarget user1 = AuthPolicyLockTarget.user(1L);
        AuthPolicyLockTarget user2 = AuthPolicyLockTarget.user(2L);
        when(resolver.resolve(args)).thenReturn(List.of(user1), List.of(user1),
            List.of(user1, user2), List.of(user1, user2));
        when(joinPoint.proceed()).thenAnswer(invocation -> {
            AuthPolicyWriteLockContext.requireUsersLocked(List.of(2L));
            return "retry";
        }).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder order = inOrder(lock1, refreshSessionStore, lock1Retry, lock2, joinPoint);
        order.verify(lock1).close();
        order.verify(refreshSessionStore).lockUserPolicy(1L);
        order.verify(refreshSessionStore).lockUserPolicy(2L);
        order.verify(joinPoint).proceed();
        order.verify(lock2).close();
        order.verify(lock1Retry).close();
        AuthPolicyWriteLockContext.requireUsersLocked(List.of(999L));
    }

    @Test
    void shouldAcquireRoleLocksBeforePolicyLocksAndReleaseInReverseOrder() throws Throwable {
        useTargetMethod("updateWithRole");
        AuthPolicyLock roleLock3 = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock5 = mock(AuthPolicyLock.class);
        AuthPolicyLock userLock = mock(AuthPolicyLock.class);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock3);
        when(rolePolicyLockManager.lock(eq(5L), anyLong())).thenReturn(roleLock5);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(userLock);
        Object[] roleArgs = {9L};
        when(joinPoint.getArgs()).thenReturn(roleArgs);
        when(roleResolver.resolve(roleArgs)).thenReturn(Arrays.asList(5L, null, 3L, 5L));
        when(resolver.resolve(roleArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(rolePolicyLockManager, refreshSessionStore);
        lockOrder.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        lockOrder.verify(rolePolicyLockManager).lock(eq(5L), anyLong());
        lockOrder.verify(refreshSessionStore).lockUserPolicy(1L);
        InOrder releaseOrder = inOrder(userLock, roleLock3, roleLock5);
        releaseOrder.verify(userLock).close();
        releaseOrder.verify(roleLock5).close();
        releaseOrder.verify(roleLock3).close();
    }

    @Test
    void shouldAcquireMenuLocksBeforeRoleAndPolicyLocksAndReleaseInReverseOrder()
        throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock7 = mock(AuthPolicyLock.class);
        AuthPolicyLock menuLock8 = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        AuthPolicyLock userLock = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenReturn(menuLock7);
        when(menuPolicyLockManager.lock(eq(8L), anyLong())).thenReturn(menuLock8);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(userLock);
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(Arrays.asList(8L, null, 7L, 8L));
        when(roleResolver.resolve(menuArgs)).thenReturn(List.of(3L));
        when(resolver.resolve(menuArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(menuPolicyLockManager, rolePolicyLockManager,
            refreshSessionStore);
        lockOrder.verify(menuPolicyLockManager).lock(eq(7L), anyLong());
        lockOrder.verify(menuPolicyLockManager).lock(eq(8L), anyLong());
        lockOrder.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        lockOrder.verify(refreshSessionStore).lockUserPolicy(1L);
        InOrder releaseOrder = inOrder(userLock, roleLock, menuLock8, menuLock7);
        releaseOrder.verify(userLock).close();
        releaseOrder.verify(roleLock).close();
        releaseOrder.verify(menuLock8).close();
        releaseOrder.verify(menuLock7).close();
    }

    @Test
    void shouldRetryWithFullMenuTargetsWhenNewMenuAppearsAfterLock() throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock7 = mock(AuthPolicyLock.class);
        AuthPolicyLock menuLock7Retry = mock(AuthPolicyLock.class);
        AuthPolicyLock menuLock8 = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong()))
            .thenReturn(menuLock7, menuLock7Retry);
        when(menuPolicyLockManager.lock(eq(8L), anyLong())).thenReturn(menuLock8);
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs))
            .thenReturn(List.of(7L), List.of(7L, 8L), List.of(7L, 8L));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        verify(menuPolicyLockManager, times(2)).lock(eq(7L), anyLong());
        verify(menuPolicyLockManager).lock(eq(8L), anyLong());
        InOrder order = inOrder(menuResolver, menuPolicyLockManager, menuLock7, menuLock7Retry,
            menuLock8, joinPoint);
        order.verify(menuResolver).resolve(menuArgs);
        order.verify(menuPolicyLockManager).lock(eq(7L), anyLong());
        order.verify(menuResolver).resolve(menuArgs);
        order.verify(menuLock7).close();
        order.verify(menuPolicyLockManager).lock(eq(7L), anyLong());
        order.verify(menuPolicyLockManager).lock(eq(8L), anyLong());
        order.verify(menuResolver).resolve(menuArgs);
        order.verify(joinPoint).proceed();
        order.verify(menuLock8).close();
        order.verify(menuLock7Retry).close();
    }

    @Test
    void shouldRetryWhenNewRoleAppearsAfterRoleLock() throws Throwable {
        useTargetMethod("updateWithRole");
        AuthPolicyLock roleLock3 = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock3Retry = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock5 = mock(AuthPolicyLock.class);
        AuthPolicyLock userLock1 = mock(AuthPolicyLock.class);
        AuthPolicyLock userLock2 = mock(AuthPolicyLock.class);
        when(rolePolicyLockManager.lock(eq(3L), anyLong()))
            .thenReturn(roleLock3, roleLock3Retry);
        when(rolePolicyLockManager.lock(eq(5L), anyLong())).thenReturn(roleLock5);
        when(refreshSessionStore.lockUserPolicy(1L)).thenReturn(userLock1, userLock2);
        Object[] roleArgs = {9L};
        when(joinPoint.getArgs()).thenReturn(roleArgs);
        when(roleResolver.resolve(roleArgs))
            .thenReturn(List.of(3L), List.of(3L, 5L), List.of(3L, 5L));
        when(resolver.resolve(roleArgs))
            .thenReturn(List.of(AuthPolicyLockTarget.user(1L)),
                List.of(AuthPolicyLockTarget.user(1L)),
                List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        verify(rolePolicyLockManager, times(2)).lock(eq(3L), anyLong());
        verify(rolePolicyLockManager).lock(eq(5L), anyLong());
        verify(refreshSessionStore, times(2)).lockUserPolicy(1L);
        InOrder order = inOrder(roleResolver, rolePolicyLockManager, refreshSessionStore,
            userLock1, roleLock3, roleLock3Retry, roleLock5, userLock2, joinPoint);
        order.verify(roleResolver).resolve(roleArgs);
        order.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        order.verify(refreshSessionStore).lockUserPolicy(1L);
        order.verify(roleResolver).resolve(roleArgs);
        order.verify(userLock1).close();
        order.verify(roleLock3).close();
        order.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        order.verify(rolePolicyLockManager).lock(eq(5L), anyLong());
        order.verify(refreshSessionStore).lockUserPolicy(1L);
        order.verify(roleResolver).resolve(roleArgs);
        order.verify(joinPoint).proceed();
        order.verify(userLock2).close();
        order.verify(roleLock5).close();
        order.verify(roleLock3Retry).close();
    }

    @Test
    void shouldReleaseFirstRoleLockWhenLaterRoleLockFails() throws Throwable {
        useTargetMethod("updateWithRole");
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        when(rolePolicyLockManager.lock(eq(5L), anyLong()))
            .thenThrow(new IllegalStateException("role lock failed"));
        Object[] roleArgs = {9L};
        when(joinPoint.getArgs()).thenReturn(roleArgs);
        when(roleResolver.resolve(roleArgs)).thenReturn(List.of(3L, 5L));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("role lock failed");
        verify(roleLock).close();
        verifyNoInteractions(refreshSessionStore);
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReleaseRoleLocksWhenLaterPolicyLockFails() throws NoSuchMethodException {
        useTargetMethod("updateWithRole");
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        when(refreshSessionStore.lockUserPolicy(1L))
            .thenThrow(new IllegalStateException("lock failed"));
        Object[] roleArgs = {9L};
        when(joinPoint.getArgs()).thenReturn(roleArgs);
        when(roleResolver.resolve(roleArgs)).thenReturn(List.of(3L));
        when(resolver.resolve(roleArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("lock failed");
        verify(roleLock).close();
    }

    @Test
    void shouldThrowTooManyRequestsWhenTargetsKeepChanging() throws Throwable {
        AtomicInteger size = new AtomicInteger();
        when(resolver.resolve(any())).thenAnswer(invocation -> {
            int current = size.incrementAndGet();
            List<AuthPolicyLockTarget> targets = new ArrayList<>();
            for (int i = 1; i <= current; i++) {
                targets.add(AuthPolicyLockTarget.user((long) i));
            }
            return targets;
        });
        List<AuthPolicyLock> acquired = Collections.synchronizedList(new ArrayList<>());
        when(refreshSessionStore.lockUserPolicy(anyLong())).thenAnswer(invocation -> {
            AuthPolicyLock lock = mock(AuthPolicyLock.class);
            acquired.add(lock);
            return lock;
        });

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(RefreshTokenException.class)
            .hasMessage("认证策略目标持续变化，请稍后重试");
        assertThat(size.get()).isEqualTo(9);
        assertThat(acquired).hasSize(36);
        for (AuthPolicyLock lock : acquired) {
            verify(lock, times(1)).close();
        }
        verify(joinPoint, never()).proceed();
        verifyNoInteractions(rolePolicyLockManager);
    }

    @Test
    void shouldRejectNonNumericUserKey() {
        when(resolver.resolve(args)).thenReturn(Arrays
            .asList(new AuthPolicyLockTarget(AuthPolicyLockTarget.Type.USER, "not-number")));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("不是有效数字");
        verifyNoInteractions(refreshSessionStore);
    }

    public static class TestResolver implements AuthPolicyLockTargetResolver {

        @Override
        public Collection<AuthPolicyLockTarget> resolve(Object[] args) {
            return List.of();
        }
    }

    public static class TestRoleResolver implements RolePolicyLockTargetResolver {

        @Override
        public Collection<Long> resolve(Object[] args) {
            return List.of();
        }
    }

    public static class TestMenuResolver implements MenuPolicyLockTargetResolver {

        @Override
        public Collection<Long> resolve(Object[] args) {
            return List.of();
        }
    }

    public static class AnnotatedTarget {

        @AuthPolicyWriteLockWithRecheck(value = TestResolver.class, role = TestRoleResolver.class)
        public String update(Long id, List<Long> userIds) {
            return "ok";
        }

        @AuthPolicyWriteLockWithRecheck(value = TestResolver.class, role = TestRoleResolver.class)
        public String updateWithRole(Long id, List<Long> userIds) {
            return "ok";
        }

        @AuthPolicyWriteLockWithRecheck(value = TestResolver.class, role = TestRoleResolver.class,
            menu = TestMenuResolver.class)
        public String updateWithMenu(Long id, List<Long> userIds) {
            return "ok";
        }
    }
}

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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 认证策略写锁（锁后复核目标集合）切面测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AuthPolicyWriteLockWithRecheckAspectTest {

    private AuthPolicyLockManager authPolicyLockManager;
    private ApplicationContext applicationContext;
    private TestResolver resolver;
    private TestRoleResolver roleResolver;
    private TestMenuResolver menuResolver;
    private MenuPolicyLockManager menuPolicyLockManager;
    private RolePolicyLockManager rolePolicyLockManager;
    private AuthPolicyWriteLockWithRecheckAspect aspect;
    private AtomicLong nanoClock;
    private ProceedingJoinPoint joinPoint;
    private MethodSignature signature;
    private Object[] args;

    @BeforeEach
    void setUp() throws Exception {
        authPolicyLockManager = mock(AuthPolicyLockManager.class);
        nanoClock = new AtomicLong();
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
        aspect = new AuthPolicyWriteLockWithRecheckAspect(applicationContext,
            menuPolicyLockManager, rolePolicyLockManager, authPolicyLockManager,
            nanoClock::get);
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
        verifyNoInteractions(authPolicyLockManager);
    }

    @Test
    void shouldAcquireSortedAndReleaseReverseWhenProceedSucceeds() throws Throwable {
        AuthPolicyLock lock1 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock2 = mock(AuthPolicyLock.class);
        AuthPolicyLock lock3 = mock(AuthPolicyLock.class);
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(lock1);
        when(authPolicyLockManager.lockUser(eq(2L), anyLong())).thenReturn(lock2);
        when(authPolicyLockManager.lockTenantWrite(eq(5L), anyLong())).thenReturn(lock3);
        List<AuthPolicyLockTarget> targets = Arrays.asList(AuthPolicyLockTarget.tenant(5L),
            AuthPolicyLockTarget.user(2L), null, AuthPolicyLockTarget.user(1L),
            AuthPolicyLockTarget.user(1L));
        when(resolver.resolve(args)).thenReturn(targets);
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(authPolicyLockManager);
        lockOrder.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
        lockOrder.verify(authPolicyLockManager).lockUser(eq(2L), anyLong());
        lockOrder.verify(authPolicyLockManager).lockTenantWrite(eq(5L), anyLong());
        InOrder releaseOrder = inOrder(lock3, lock2, lock1);
        releaseOrder.verify(lock3).close();
        releaseOrder.verify(lock2).close();
        releaseOrder.verify(lock1).close();
    }

    @Test
    void shouldReleaseLocksWhenProceedThrows() throws Throwable {
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(lock);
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(lock1);
        when(authPolicyLockManager.lockUser(eq(2L), anyLong()))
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(lock1, lock1Retry);
        when(authPolicyLockManager.lockUser(eq(2L), anyLong())).thenReturn(lock2);
        AuthPolicyLockTarget user1 = AuthPolicyLockTarget.user(1L);
        AuthPolicyLockTarget user2 = AuthPolicyLockTarget.user(2L);
        when(resolver.resolve(args))
            .thenReturn(List.of(user1), List.of(user1, user2), List.of(user1, user2));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        verify(authPolicyLockManager, times(2)).lockUser(eq(1L), anyLong());
        verify(authPolicyLockManager).lockUser(eq(2L), anyLong());
        InOrder order = inOrder(resolver, authPolicyLockManager, joinPoint, lock1, lock2,
            lock1Retry);
        order.verify(resolver).resolve(args);
        order.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
        order.verify(resolver).resolve(args);
        order.verify(lock1).close();
        order.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
        order.verify(authPolicyLockManager).lockUser(eq(2L), anyLong());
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(lock1, lock1Retry);
        when(authPolicyLockManager.lockUser(eq(2L), anyLong())).thenReturn(lock2);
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
        InOrder order = inOrder(lock1, authPolicyLockManager, lock1Retry, lock2, joinPoint);
        order.verify(lock1).close();
        order.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
        order.verify(authPolicyLockManager).lockUser(eq(2L), anyLong());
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(userLock);
        Object[] roleArgs = {9L};
        when(joinPoint.getArgs()).thenReturn(roleArgs);
        when(roleResolver.resolve(roleArgs)).thenReturn(Arrays.asList(5L, null, 3L, 5L));
        when(resolver.resolve(roleArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(rolePolicyLockManager, authPolicyLockManager);
        lockOrder.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        lockOrder.verify(rolePolicyLockManager).lock(eq(5L), anyLong());
        lockOrder.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(userLock);
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(Arrays.asList(8L, null, 7L, 8L));
        when(roleResolver.resolve(menuArgs)).thenReturn(List.of(3L));
        when(resolver.resolve(menuArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(joinPoint.proceed()).thenReturn("ok");

        Object result = aspect.execute(joinPoint);

        assertThat(result).isEqualTo("ok");
        InOrder lockOrder = inOrder(menuPolicyLockManager, rolePolicyLockManager,
            authPolicyLockManager);
        lockOrder.verify(menuPolicyLockManager).lock(eq(7L), anyLong());
        lockOrder.verify(menuPolicyLockManager).lock(eq(8L), anyLong());
        lockOrder.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        lockOrder.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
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
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenReturn(userLock1, userLock2);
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
        verify(authPolicyLockManager, times(2)).lockUser(eq(1L), anyLong());
        InOrder order = inOrder(roleResolver, rolePolicyLockManager, authPolicyLockManager,
            userLock1, roleLock3, roleLock3Retry, roleLock5, userLock2, joinPoint);
        order.verify(roleResolver).resolve(roleArgs);
        order.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        order.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
        order.verify(roleResolver).resolve(roleArgs);
        order.verify(userLock1).close();
        order.verify(roleLock3).close();
        order.verify(rolePolicyLockManager).lock(eq(3L), anyLong());
        order.verify(rolePolicyLockManager).lock(eq(5L), anyLong());
        order.verify(authPolicyLockManager).lockUser(eq(1L), anyLong());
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
        verifyNoInteractions(authPolicyLockManager);
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReleaseRoleLocksWhenLaterPolicyLockFails() throws NoSuchMethodException {
        useTargetMethod("updateWithRole");
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        when(authPolicyLockManager.lockUser(eq(1L), anyLong()))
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
        when(authPolicyLockManager.lockUser(anyLong(), anyLong())).thenAnswer(invocation -> {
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
        verifyNoInteractions(authPolicyLockManager);
    }

    @Test
    void shouldPassRemainingDeadlineBudgetToLaterPolicyLocks() throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        AuthPolicyLock policyLock = mock(AuthPolicyLock.class);
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(List.of(7L));
        when(roleResolver.resolve(menuArgs)).thenReturn(List.of(3L));
        when(resolver.resolve(menuArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenAnswer(invocation -> {
            nanoClock.addAndGet(TimeUnit.MILLISECONDS.toNanos(1200L));
            return menuLock;
        });
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenAnswer(invocation -> {
            nanoClock.addAndGet(TimeUnit.MILLISECONDS.toNanos(800L));
            return roleLock;
        });
        when(authPolicyLockManager.lockUser(eq(1L), anyLong())).thenAnswer(invocation -> {
            assertThat(invocation.getArgument(1, Long.class)).isEqualTo(3000L);
            return policyLock;
        });
        when(joinPoint.proceed()).thenReturn("ok");

        assertThat(aspect.execute(joinPoint)).isEqualTo("ok");
        verify(menuPolicyLockManager).lock(7L, 5000L);
        verify(rolePolicyLockManager).lock(3L, 3800L);
        verify(authPolicyLockManager).lockUser(1L, 3000L);
    }

    @Test
    void shouldShareDeadlineAcrossRetriesAndStopBeforeNextLock() throws Throwable {
        AuthPolicyLock firstLock = mock(AuthPolicyLock.class);
        AuthPolicyLock retryLock = mock(AuthPolicyLock.class);
        AuthPolicyLockTarget user1 = AuthPolicyLockTarget.user(1L);
        AuthPolicyLockTarget user2 = AuthPolicyLockTarget.user(2L);
        when(authPolicyLockManager.lockUser(eq(1L), anyLong()))
            .thenAnswer(invocation -> {
                nanoClock.addAndGet(TimeUnit.MILLISECONDS.toNanos(3000L));
                return firstLock;
            })
            .thenAnswer(invocation -> {
                nanoClock.addAndGet(TimeUnit.MILLISECONDS.toNanos(3000L));
                return retryLock;
            });
        when(resolver.resolve(args))
            .thenReturn(List.of(user1), List.of(user1, user2));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(RefreshTokenException.class)
            .hasMessage("获取认证策略写锁超时，请稍后重试");
        verify(authPolicyLockManager).lockUser(1L, 5000L);
        verify(authPolicyLockManager).lockUser(1L, 2000L);
        verify(authPolicyLockManager, never()).lockUser(eq(2L), anyLong());
        verify(firstLock).close();
        verify(retryLock).close();
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReleaseAcquiredMenusWhenLaterMenuLockFails() throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock7 = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenReturn(menuLock7);
        when(menuPolicyLockManager.lock(eq(8L), anyLong()))
            .thenThrow(new IllegalStateException("menu lock failed"));
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(List.of(7L, 8L));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("menu lock failed");
        verify(menuLock7).close();
        verifyNoInteractions(rolePolicyLockManager, authPolicyLockManager);
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReleaseMenuLocksWhenLaterRoleLockFails() throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenReturn(menuLock);
        when(rolePolicyLockManager.lock(eq(3L), anyLong()))
            .thenThrow(new IllegalStateException("role lock failed"));
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(List.of(7L));
        when(roleResolver.resolve(menuArgs)).thenReturn(List.of(3L));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("role lock failed");
        verify(menuLock).close();
        verifyNoInteractions(authPolicyLockManager);
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReleaseMenuAndRoleLocksWhenPolicyLockFails() throws Throwable {
        useTargetMethod("updateWithMenu");
        AuthPolicyLock menuLock = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenReturn(menuLock);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        when(authPolicyLockManager.lockUser(eq(1L), anyLong()))
            .thenThrow(new IllegalStateException("policy lock failed"));
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(List.of(7L));
        when(roleResolver.resolve(menuArgs)).thenReturn(List.of(3L));
        when(resolver.resolve(menuArgs)).thenReturn(List.of(AuthPolicyLockTarget.user(1L)));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("policy lock failed");
        verify(roleLock).close();
        verify(menuLock).close();
        verify(joinPoint, never()).proceed();
    }

    @Test
    void shouldReuseResolvedMenuIdsForMenuAwareRoleResolver() throws Throwable {
        useTargetMethod("updateWithMenuAwareRole");
        MenuAwareRoleResolver menuAwareRoleResolver = mock(MenuAwareRoleResolver.class);
        when(applicationContext.getBean(MenuAwareRoleResolver.class))
            .thenReturn(menuAwareRoleResolver);
        AuthPolicyLock menuLock = mock(AuthPolicyLock.class);
        AuthPolicyLock roleLock = mock(AuthPolicyLock.class);
        when(menuPolicyLockManager.lock(eq(7L), anyLong())).thenReturn(menuLock);
        when(rolePolicyLockManager.lock(eq(3L), anyLong())).thenReturn(roleLock);
        Object[] menuArgs = {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(menuArgs);
        when(menuResolver.resolve(menuArgs)).thenReturn(List.of(7L));
        when(menuAwareRoleResolver.resolve(menuArgs, List.of(7L))).thenReturn(List.of(3L));
        when(joinPoint.proceed()).thenReturn("ok");

        assertThat(aspect.execute(joinPoint)).isEqualTo("ok");
        verify(menuAwareRoleResolver, times(2)).resolve(menuArgs, List.of(7L));
        verify(menuAwareRoleResolver, never()).resolve(any());
    }

    @Test
    void shouldRejectNonNumericClientKeyWaitComputation() {
        // 非数字租户键同样必须在校验阶段拒绝，避免策略锁键与 Starter 不一致
        when(resolver.resolve(args)).thenReturn(Arrays.asList(
            new AuthPolicyLockTarget(AuthPolicyLockTarget.Type.TENANT, "not-number")));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("不是有效数字");
        verifyNoInteractions(authPolicyLockManager);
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

    public static class MenuAwareRoleResolver
        implements MenuAwareRolePolicyLockTargetResolver {

        @Override
        public Collection<Long> resolve(Object[] args) {
            return List.of();
        }

        @Override
        public Collection<Long> resolve(Object[] args, Collection<Long> menuIds) {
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

        @AuthPolicyWriteLockWithRecheck(value = TestResolver.class,
            role = MenuAwareRoleResolver.class, menu = TestMenuResolver.class)
        public String updateWithMenuAwareRole(Long id, List<Long> userIds) {
            return "ok";
        }
    }
}

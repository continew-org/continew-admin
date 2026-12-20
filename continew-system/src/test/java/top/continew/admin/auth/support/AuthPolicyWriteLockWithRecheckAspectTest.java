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
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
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
    private AuthPolicyWriteLockWithRecheckAspect aspect;
    private ProceedingJoinPoint joinPoint;
    private Object[] args;

    @BeforeEach
    void setUp() throws Exception {
        refreshSessionStore = mock(RefreshSessionStore.class);
        applicationContext = mock(ApplicationContext.class);
        resolver = mock(TestResolver.class);
        when(applicationContext.getBean(TestResolver.class)).thenReturn(resolver);
        aspect = new AuthPolicyWriteLockWithRecheckAspect(refreshSessionStore,
            applicationContext);
        joinPoint = mock(ProceedingJoinPoint.class);
        Method method = AnnotatedTarget.class.getMethod("update", Long.class, List.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(signature.getMethod()).thenReturn(method);
        when(joinPoint.getSignature()).thenReturn(signature);
        when(joinPoint.getTarget()).thenReturn(new AnnotatedTarget());
        args = new Object[] {9L, List.of(1L)};
        when(joinPoint.getArgs()).thenReturn(args);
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
        InOrder order = inOrder(lock1, lock1Retry, lock2);
        order.verify(lock1).close();
        order.verify(lock2).close();
        order.verify(lock1Retry).close();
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
        when(refreshSessionStore.lockUserPolicy(anyLong()))
            .thenAnswer(invocation -> mock(AuthPolicyLock.class));

        assertThatThrownBy(() -> aspect.execute(joinPoint))
            .isInstanceOf(RefreshTokenException.class)
            .hasMessage("认证策略目标持续变化，请稍后重试");
        verify(joinPoint, never()).proceed();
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

    public static class AnnotatedTarget {

        @AuthPolicyWriteLockWithRecheck(TestResolver.class)
        public String update(Long id, List<Long> userIds) {
            return "ok";
        }
    }
}

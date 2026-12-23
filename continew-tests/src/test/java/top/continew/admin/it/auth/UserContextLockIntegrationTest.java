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

package top.continew.admin.it.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.auth.support.AuthPolicyLockManager;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * 用户上下文写入锁集成测试（L2）
 *
 * <p>
 * 使用真实 Redis 锁验证同一用户策略写操作串行化、不同用户互不阻塞（不引入全局租户串行化），
 * 且动作异常后锁仍会释放。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class UserContextLockIntegrationTest extends BaseIntegrationTest {

    private static final Long USER_A = 990000000000050001L;
    private static final Long USER_B = 990000000000050002L;
    private static final String USER_LOCK_CHANNEL_PREFIX =
        "redisson_lock__channel:{AUTH:REFRESH:V1:LOCK:USER:";

    @Autowired
    private UserContextLock userContextLock;

    @Autowired
    private RefreshSessionStore refreshSessionStore;

    @Autowired
    private RedissonClient redissonClient;

    @Autowired
    private ApplicationContext applicationContext;

    @Test
    void shouldSerializeSameUserAndNotBlockDifferentUsers() throws Exception {
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch secondEntered = new CountDownLatch(1);
        CountDownLatch otherEntered = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(3);
        try {
            // 首线程直接持有 Starter 用户策略锁，验证 UserContextLock 使用同一锁键而非本机独立锁
            Future<?> first = executor.submit(() -> {
                try (AuthPolicyLock ignored = refreshSessionStore.lockUserPolicy(USER_A)) {
                    firstEntered.countDown();
                    await(releaseFirst);
                }
            });
            assertTrue(firstEntered.await(5, TimeUnit.SECONDS));
            Future<?> second = executor.submit(() -> {
                secondStarted.countDown();
                userContextLock.execute(USER_A, secondEntered::countDown);
            });
            Future<?> other = executor.submit(
                () -> userContextLock.execute(USER_B, otherEntered::countDown));
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            // 竞争者已订阅 Redisson 锁通知频道，证明其确实在 Redis 锁上阻塞而非尚未调度
            RTopic topic = redissonClient
                .getTopic(USER_LOCK_CHANNEL_PREFIX + USER_A + "}");
            Awaitility.await()
                .atMost(Duration.ofSeconds(5))
                .until(() -> topic.countSubscribers() > 0);

            // 不同用户不受同一用户锁阻塞，不引入全局串行化
            assertThat(otherEntered.await(5, TimeUnit.SECONDS)).isTrue();
            // 锁仍由首线程持有时，同一用户竞争者不应进入受保护动作
            assertThat(secondEntered.getCount()).isEqualTo(1);
            releaseFirst.countDown();
            assertThat(secondEntered.await(5, TimeUnit.SECONDS)).isTrue();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            other.get(5, TimeUnit.SECONDS);
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void shouldSharePolicyLockKeysWithStarterForUserTenantAndClient() throws Exception {
        AuthPolicyLockManager authPolicyLockManager = applicationContext.getBean(
            AuthPolicyLockManager.class);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            assertContendsWithStarterLock(executor,
                () -> refreshSessionStore.lockUserPolicy(USER_A),
                () -> authPolicyLockManager.lockUser(USER_A, 200L),
                () -> authPolicyLockManager.lockUser(USER_B, 200L));
            assertContendsWithStarterLock(executor,
                () -> refreshSessionStore.lockTenantPolicyWrite(42L),
                () -> authPolicyLockManager.lockTenantWrite(42L, 200L),
                () -> authPolicyLockManager.lockTenantWrite(43L, 200L));
            assertContendsWithStarterLock(executor,
                () -> refreshSessionStore.lockClientPolicyWrite("it-client"),
                () -> authPolicyLockManager.lockClientWrite("it-client", 200L),
                () -> authPolicyLockManager.lockClientWrite("it-other-client", 200L));
        } finally {
            executor.shutdownNow();
        }
    }

    private static void assertContendsWithStarterLock(ExecutorService executor,
        Supplier<AuthPolicyLock> starterLockSupplier,
        Supplier<AuthPolicyLock> managedLockSupplier,
        Supplier<AuthPolicyLock> independentLockSupplier) throws Exception {
        CountDownLatch held = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Future<?> holder = executor.submit(() -> {
            try (AuthPolicyLock ignored = starterLockSupplier.get()) {
                held.countDown();
                await(release);
            }
        });
        try {
            assertTrue(held.await(5, TimeUnit.SECONDS));
            assertThatThrownBy(() -> {
                try (AuthPolicyLock ignored = managedLockSupplier.get()) {
                    fail("Starter 持锁期间不应取得同一策略锁");
                }
            }).isInstanceOf(RefreshTokenException.class)
                .hasMessage("认证请求正在处理中，请稍后重试");
            try (AuthPolicyLock ignored = independentLockSupplier.get()) {
                assertThat(ignored).isNotNull();
            }
        } finally {
            release.countDown();
        }
        holder.get(5, TimeUnit.SECONDS);
        try (AuthPolicyLock ignored = managedLockSupplier.get()) {
            assertThat(ignored).isNotNull();
        }
    }

    @Test
    void shouldReleaseLockAfterActionFailure() throws Exception {
        assertThatThrownBy(() -> userContextLock.execute(USER_A, () -> {
            throw new IllegalStateException("boom");
        })).isInstanceOf(IllegalStateException.class).hasMessage("boom");

        CountDownLatch entered = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<?> next =
                executor.submit(() -> userContextLock.execute(USER_A, entered::countDown));
            assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
            next.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待被中断", e);
        }
    }
}

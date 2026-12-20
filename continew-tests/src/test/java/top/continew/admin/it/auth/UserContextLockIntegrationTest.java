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

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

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

    @Autowired
    private UserContextLock userContextLock;

    @Autowired
    private RefreshSessionStore refreshSessionStore;

    @Test
    void shouldSerializeSameUserAndNotBlockDifferentUsers() throws Exception {
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch secondEntered = new CountDownLatch(1);
        CountDownLatch otherEntered = new CountDownLatch(1);
        AtomicReference<Thread> secondThread = new AtomicReference<>();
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
                secondThread.set(Thread.currentThread());
                secondStarted.countDown();
                userContextLock.execute(USER_A, secondEntered::countDown);
            });
            Future<?> other = executor.submit(
                () -> userContextLock.execute(USER_B, otherEntered::countDown));
            assertTrue(secondStarted.await(5, TimeUnit.SECONDS));
            // 先确认第二个线程确实在等待锁，而不是尚未调度到加锁位置
            assertTrue(awaitWaiting(secondThread.get(), 5, TimeUnit.SECONDS),
                "同一用户锁竞争者应进入等待锁状态");

            // 不同用户不受同一用户锁阻塞，不引入全局串行化
            assertThat(otherEntered.await(5, TimeUnit.SECONDS)).isTrue();
            // 同一用户的后续动作必须等待前一个动作释放锁
            assertThat(secondEntered.await(300, TimeUnit.MILLISECONDS)).isFalse();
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

    private static boolean awaitWaiting(Thread thread, long timeout, TimeUnit unit)
        throws InterruptedException {
        long deadline = System.nanoTime() + unit.toNanos(timeout);
        while (System.nanoTime() < deadline) {
            if (!thread.isAlive()) {
                return false;
            }
            Thread.State state = thread.getState();
            if (state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING
                || state == Thread.State.BLOCKED) {
                return true;
            }
            Thread.sleep(10);
        }
        return false;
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

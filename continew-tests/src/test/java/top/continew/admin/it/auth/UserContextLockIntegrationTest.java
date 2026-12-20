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

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

    @Test
    void shouldSerializeSameUserAndNotBlockDifferentUsers() throws Exception {
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondAttempted = new CountDownLatch(1);
        CountDownLatch secondEntered = new CountDownLatch(1);
        CountDownLatch otherEntered = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(3);
        try {
            Future<?> first = executor.submit(() -> userContextLock.execute(USER_A, () -> {
                firstEntered.countDown();
                await(releaseFirst);
            }));
            assertTrue(firstEntered.await(5, TimeUnit.SECONDS));
            Future<?> second = executor.submit(() -> {
                secondAttempted.countDown();
                userContextLock.execute(USER_A, secondEntered::countDown);
            });
            Future<?> other = executor.submit(
                () -> userContextLock.execute(USER_B, otherEntered::countDown));
            assertTrue(secondAttempted.await(5, TimeUnit.SECONDS));

            // 不同用户不受同一用户锁阻塞，不引入全局串行化
            assertThat(otherEntered.await(5, TimeUnit.SECONDS)).isTrue();
            // 同一用户的后续动作必须等待前一个动作释放锁
            assertThat(secondEntered.await(500, TimeUnit.MILLISECONDS)).isFalse();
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

    private static void await(CountDownLatch latch) {
        try {
            assertTrue(latch.await(10, TimeUnit.SECONDS));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待被中断", e);
        }
    }
}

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

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;

import java.util.concurrent.TimeUnit;

/**
 * 菜单级认证策略写锁测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuPolicyLockManagerTest {

    @Test
    void shouldAcquireAndReleaseMenuLockWithSharedPrefix() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock rLock = mock(RLock.class);
        when(redissonClient.getLock("AUTH:REFRESH:V1:LOCK:MENU:9")).thenReturn(rLock);
        when(rLock.tryLock(5000L, -1L, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(true);
        MenuPolicyLockManager manager = new MenuPolicyLockManager(redissonClient);

        AuthPolicyLock lock = manager.lock(9L);
        lock.close();

        verify(redissonClient).getLock("AUTH:REFRESH:V1:LOCK:MENU:9");
        verify(rLock).tryLock(5000L, -1L, TimeUnit.MILLISECONDS);
        verify(rLock).isHeldByCurrentThread();
        verify(rLock).unlock();
    }

    @Test
    void shouldAcquireMenuLockWithCustomWaitMillis() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock rLock = mock(RLock.class);
        when(redissonClient.getLock("AUTH:REFRESH:V1:LOCK:MENU:9")).thenReturn(rLock);
        when(rLock.tryLock(123L, -1L, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(rLock.isHeldByCurrentThread()).thenReturn(true);
        MenuPolicyLockManager manager = new MenuPolicyLockManager(redissonClient);

        AuthPolicyLock lock = manager.lock(9L, 123L);
        lock.close();

        verify(rLock).tryLock(123L, -1L, TimeUnit.MILLISECONDS);
        verify(rLock).unlock();
    }

    @Test
    void shouldRejectWhenMenuLockBusy() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock rLock = mock(RLock.class);
        when(redissonClient.getLock("AUTH:REFRESH:V1:LOCK:MENU:9")).thenReturn(rLock);
        when(rLock.tryLock(5000L, -1L, TimeUnit.MILLISECONDS)).thenReturn(false);
        MenuPolicyLockManager manager = new MenuPolicyLockManager(redissonClient);

        assertThatThrownBy(() -> manager.lock(9L))
            .isInstanceOf(RefreshTokenException.class)
            .hasMessage("认证请求正在处理中，请稍后重试");
    }
}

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
import org.redisson.api.RReadWriteLock;
import org.redisson.api.RedissonClient;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;

import java.util.concurrent.TimeUnit;

/**
 * 用户、租户、客户端认证策略写锁测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AuthPolicyLockManagerTest {

    @Test
    void shouldAcquireUserTenantAndClientLocksWithStarterKeys() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock userLock = mock(RLock.class);
        RLock tenantWriteLock = mock(RLock.class);
        RReadWriteLock tenantReadWrite = mock(RReadWriteLock.class);
        RLock clientWriteLock = mock(RLock.class);
        RReadWriteLock clientReadWrite = mock(RReadWriteLock.class);
        when(redissonClient.getLock("AUTH:REFRESH:V1:LOCK:USER:7")).thenReturn(userLock);
        when(redissonClient.getReadWriteLock("AUTH:REFRESH:V1:LOCK:TENANT:5"))
            .thenReturn(tenantReadWrite);
        when(tenantReadWrite.writeLock()).thenReturn(tenantWriteLock);
        when(redissonClient.getReadWriteLock("AUTH:REFRESH:V1:LOCK:CLIENT:web"))
            .thenReturn(clientReadWrite);
        when(clientReadWrite.writeLock()).thenReturn(clientWriteLock);
        when(userLock.tryLock(4000L, -1L, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(tenantWriteLock.tryLock(3000L, -1L, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(clientWriteLock.tryLock(2000L, -1L, TimeUnit.MILLISECONDS)).thenReturn(true);
        when(userLock.isHeldByCurrentThread()).thenReturn(true);
        when(tenantWriteLock.isHeldByCurrentThread()).thenReturn(true);
        when(clientWriteLock.isHeldByCurrentThread()).thenReturn(true);
        AuthPolicyLockManager manager = new AuthPolicyLockManager(redissonClient);

        AuthPolicyLock userPolicyLock = manager.lockUser(7L, 4000L);
        AuthPolicyLock tenantPolicyLock = manager.lockTenantWrite(5L, 3000L);
        AuthPolicyLock clientPolicyLock = manager.lockClientWrite("web", 2000L);
        clientPolicyLock.close();
        tenantPolicyLock.close();
        userPolicyLock.close();

        verify(redissonClient).getLock("AUTH:REFRESH:V1:LOCK:USER:7");
        verify(redissonClient).getReadWriteLock("AUTH:REFRESH:V1:LOCK:TENANT:5");
        verify(redissonClient).getReadWriteLock("AUTH:REFRESH:V1:LOCK:CLIENT:web");
        verify(tenantReadWrite).writeLock();
        verify(clientReadWrite).writeLock();
        verify(userLock).tryLock(4000L, -1L, TimeUnit.MILLISECONDS);
        verify(tenantWriteLock).tryLock(3000L, -1L, TimeUnit.MILLISECONDS);
        verify(clientWriteLock).tryLock(2000L, -1L, TimeUnit.MILLISECONDS);
        verify(userLock).unlock();
        verify(tenantWriteLock).unlock();
        verify(clientWriteLock).unlock();
    }

    @Test
    void shouldRejectWhenPolicyLockBusy() throws Exception {
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock userLock = mock(RLock.class);
        when(redissonClient.getLock("AUTH:REFRESH:V1:LOCK:USER:7")).thenReturn(userLock);
        when(userLock.tryLock(123L, -1L, TimeUnit.MILLISECONDS)).thenReturn(false);
        AuthPolicyLockManager manager = new AuthPolicyLockManager(redissonClient);

        assertThatThrownBy(() -> manager.lockUser(7L, 123L))
            .isInstanceOf(RefreshTokenException.class)
            .hasMessage("认证请求正在处理中，请稍后重试");
    }
}

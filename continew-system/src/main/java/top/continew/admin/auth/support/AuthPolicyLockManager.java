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

import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;

/**
 * 用户、租户、客户端级认证策略写锁
 *
 * <p>锁键与 Starter 会话刷新锁一致，等待时长由调用方按共享截止时间计算后传入。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class AuthPolicyLockManager {

    private static final String USER_POLICY_LOCK_PREFIX = "AUTH:REFRESH:V1:LOCK:USER:";
    private static final String TENANT_POLICY_LOCK_PREFIX = "AUTH:REFRESH:V1:LOCK:TENANT:";
    private static final String CLIENT_POLICY_LOCK_PREFIX = "AUTH:REFRESH:V1:LOCK:CLIENT:";

    private final RedissonClient redissonClient;

    /**
     * 获取用户认证策略写锁
     *
     * @param userId     用户 ID
     * @param waitMillis 最大等待时长（毫秒）
     * @return 认证策略锁
     */
    public AuthPolicyLock lockUser(Long userId, long waitMillis) {
        return AuthPolicyLock
            .acquire(redissonClient.getLock(USER_POLICY_LOCK_PREFIX + userId), waitMillis);
    }

    /**
     * 获取租户认证策略写锁
     *
     * @param tenantId   租户 ID
     * @param waitMillis 最大等待时长（毫秒）
     * @return 认证策略锁
     */
    public AuthPolicyLock lockTenantWrite(Long tenantId, long waitMillis) {
        RLock lock = redissonClient
            .getReadWriteLock(TENANT_POLICY_LOCK_PREFIX + tenantId)
            .writeLock();
        return AuthPolicyLock.acquire(lock, waitMillis);
    }

    /**
     * 获取客户端认证策略写锁
     *
     * @param clientKey  客户端标识
     * @param waitMillis 最大等待时长（毫秒）
     * @return 认证策略锁
     */
    public AuthPolicyLock lockClientWrite(String clientKey, long waitMillis) {
        RLock lock = redissonClient
            .getReadWriteLock(CLIENT_POLICY_LOCK_PREFIX + clientKey)
            .writeLock();
        return AuthPolicyLock.acquire(lock, waitMillis);
    }
}

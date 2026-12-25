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
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;

/**
 * 菜单级认证策略写锁
 *
 * <p>用于串行化菜单删除与角色菜单授权，锁顺序固定在角色与用户策略锁之前。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class MenuPolicyLockManager {

    private static final String MENU_POLICY_LOCK_PREFIX = "AUTH:REFRESH:V1:LOCK:MENU:";
    private static final long LOCK_WAIT_MILLIS = 5000L;

    private final RedissonClient redissonClient;

    /**
     * 获取菜单策略写锁
     *
     * @param menuId 菜单 ID
     * @return 认证策略锁
     */
    public AuthPolicyLock lock(Long menuId) {
        return this.lock(menuId, LOCK_WAIT_MILLIS);
    }

    /**
     * 按指定等待时长获取菜单策略写锁
     *
     * @param menuId     菜单 ID
     * @param waitMillis 最大等待时长（毫秒）
     * @return 认证策略锁
     * @since 5.0.0
     */
    public AuthPolicyLock lock(Long menuId, long waitMillis) {
        return AuthPolicyLock.acquire(redissonClient.getLock(MENU_POLICY_LOCK_PREFIX + menuId),
            waitMillis);
    }
}

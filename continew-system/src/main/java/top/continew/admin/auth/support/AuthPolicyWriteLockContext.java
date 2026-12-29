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

import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 认证策略写锁持有目标上下文
 *
 * <p>写操作在持锁期间可核对新发现的目标是否已被锁定；未纳入锁范围时抛出
 * {@link AuthPolicyWriteLockTargetChangedException}，由切面释放锁后重新解析目标并重试。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
public final class AuthPolicyWriteLockContext {

    private static final ThreadLocal<LockedTargets> CURRENT = new ThreadLocal<>();

    /**
     * 工具类禁止实例化。
     */
    private AuthPolicyWriteLockContext() {
    }

    /**
     * 写入当前线程的认证策略写锁上下文，并解析目标中的用户 ID。
     *
     * @param menuIds 菜单 ID 集合
     * @param roleIds 角色 ID 集合
     * @param targets 认证策略锁目标列表
     */
    static void set(Collection<Long> menuIds,
        Collection<Long> roleIds,
        List<AuthPolicyLockTarget> targets) {
        Set<Long> userIds = new LinkedHashSet<>();
        for (AuthPolicyLockTarget target : targets) {
            if (target.type() == AuthPolicyLockTarget.Type.USER) {
                try {
                    userIds.add(Long.valueOf(target.key()));
                } catch (NumberFormatException e) {
                    throw new IllegalStateException(target.type() + " 认证策略锁键不是有效数字："
                        + target.key(), e);
                }
            }
        }
        CURRENT.set(new LockedTargets(new LinkedHashSet<>(menuIds),
            new LinkedHashSet<>(roleIds), userIds));
    }

    /**
     * 清除当前线程的认证策略写锁上下文。
     */
    static void clear() {
        CURRENT.remove();
    }

    /**
     * 校验待操作菜单均已被当前写锁覆盖
     *
     * @param menuIds 待操作菜单 ID 集合
     */
    public static void requireMenusLocked(Collection<Long> menuIds) {
        LockedTargets lockedTargets = CURRENT.get();
        if (lockedTargets == null || menuIds == null) {
            return;
        }
        for (Long menuId : menuIds) {
            if (menuId != null && !lockedTargets.menuIds().contains(menuId)) {
                throw new AuthPolicyWriteLockTargetChangedException(
                    "认证策略锁目标发生变化，请稍后重试");
            }
        }
    }

    /**
     * 校验待操作角色均已被当前写锁覆盖
     *
     * @param roleIds 待操作角色 ID 集合
     */
    public static void requireRolesLocked(Collection<Long> roleIds) {
        LockedTargets lockedTargets = CURRENT.get();
        if (lockedTargets == null || roleIds == null) {
            return;
        }
        for (Long roleId : roleIds) {
            if (roleId != null && !lockedTargets.roleIds().contains(roleId)) {
                throw new AuthPolicyWriteLockTargetChangedException(
                    "认证策略锁目标发生变化，请稍后重试");
            }
        }
    }

    /**
     * 校验待操作用户均已被当前写锁覆盖
     *
     * @param userIds 待操作用户 ID 集合
     */
    public static void requireUsersLocked(Collection<Long> userIds) {
        LockedTargets lockedTargets = CURRENT.get();
        if (lockedTargets == null || userIds == null) {
            return;
        }
        for (Long userId : userIds) {
            if (userId != null && !lockedTargets.userIds().contains(userId)) {
                throw new AuthPolicyWriteLockTargetChangedException(
                    "认证策略锁目标发生变化，请稍后重试");
            }
        }
    }

    private record LockedTargets(Set<Long> menuIds,
        Set<Long> roleIds,
        Set<Long> userIds) {
    }

    /**
     * 持锁期间发现未锁定目标时抛出的重试信号
     */
    public static class AuthPolicyWriteLockTargetChangedException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        /**
         * 创建认证策略锁目标变更异常。
         *
         * @param message 异常消息
         */
        public AuthPolicyWriteLockTargetChangedException(String message) {
            super(message);
        }
    }
}

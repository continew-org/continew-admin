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

package top.continew.admin.auth.adapter;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 将角色变更影响的用户解析为认证会话策略锁目标
 *
 * <p>角色侧变更既影响当前已关联用户，也可能直接授予参数中指定的用户；两类用户都必须纳入锁范围，
 * 与刷新、撤销使用同一用户策略锁键串行化。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class RoleUserPolicyLockTargetResolver implements AuthPolicyLockTargetResolver {

    private final UserRoleMapper userRoleMapper;

    @Override
    public Collection<AuthPolicyLockTarget> resolve(Object[] args) {
        if (args.length == 0 || !(args[0] instanceof Long roleId)) {
            throw new IllegalArgumentException("认证角色策略锁参数无效");
        }
        Set<Long> userIds = new LinkedHashSet<>(userRoleMapper.selectList(Wrappers
            .<UserRoleDO>lambdaQuery()
            .select(UserRoleDO::getUserId)
            .eq(UserRoleDO::getRoleId, roleId))
            .stream()
            .map(UserRoleDO::getUserId)
            .toList());
        for (int i = 1; i < args.length; i++) {
            if (args[i] instanceof Collection<?> values) {
                values.stream()
                    .filter(Long.class::isInstance)
                    .map(Long.class::cast)
                    .forEach(userIds::add);
            }
        }
        List<AuthPolicyLockTarget> targets = userIds.stream()
            .map(AuthPolicyLockTarget::user)
            .toList();
        return targets;
    }
}

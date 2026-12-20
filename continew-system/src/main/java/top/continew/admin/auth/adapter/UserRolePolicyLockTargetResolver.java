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

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 将角色关联解绑影响的用户解析为认证会话策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class UserRolePolicyLockTargetResolver implements AuthPolicyLockTargetResolver {

    private final UserRoleMapper userRoleMapper;

    @Override
    public Collection<AuthPolicyLockTarget> resolve(Object[] args) {
        if (args.length == 0 || !(args[0] instanceof Collection<?> values)) {
            throw new IllegalArgumentException("认证用户角色策略锁参数无效");
        }
        List<Long> ids = values.stream()
            .filter(Long.class::isInstance)
            .map(Long.class::cast)
            .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return userRoleMapper.selectByIds(ids)
            .stream()
            .map(UserRoleDO::getUserId)
            .filter(Objects::nonNull)
            .distinct()
            .map(AuthPolicyLockTarget::user)
            .toList();
    }
}

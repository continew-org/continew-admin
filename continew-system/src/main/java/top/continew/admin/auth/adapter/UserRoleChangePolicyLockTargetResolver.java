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
import top.continew.admin.auth.support.RolePolicyLockTargetResolver;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.req.user.UserRoleUpdateReq;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 将用户角色变更涉及的当前角色与目标角色解析为角色策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class UserRoleChangePolicyLockTargetResolver implements RolePolicyLockTargetResolver {

    private final UserRoleMapper userRoleMapper;

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args.length == 2 && args[1] instanceof Long userId) {
            Set<Long> roleIds = new LinkedHashSet<>(this.listRoleIds(userId));
            Object req = args[0];
            if (req instanceof UserReq userReq) {
                this.addRoleIds(roleIds, userReq.getRoleIds());
            } else if (req instanceof UserRoleUpdateReq userRoleUpdateReq) {
                this.addRoleIds(roleIds, userRoleUpdateReq.getRoleIds());
            } else {
                throw new IllegalArgumentException("认证用户角色策略锁参数无效");
            }
            return roleIds;
        }
        if (args.length > 0 && args[0] instanceof Collection<?> values) {
            List<Long> userIds = values.stream()
                .filter(Long.class::isInstance)
                .map(Long.class::cast)
                .toList();
            if (userIds.isEmpty()) {
                return List.of();
            }
            return userRoleMapper.selectList(Wrappers.<UserRoleDO>lambdaQuery()
                .select(UserRoleDO::getRoleId)
                .in(UserRoleDO::getUserId, userIds))
                .stream()
                .map(UserRoleDO::getRoleId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        }
        throw new IllegalArgumentException("认证用户角色策略锁参数无效");
    }

    /**
     * 查询用户当前关联的角色 ID 列表。
     *
     * @param userId 用户 ID
     * @return 角色 ID 列表
     */
    private List<Long> listRoleIds(Long userId) {
        return userRoleMapper.selectList(Wrappers.<UserRoleDO>lambdaQuery()
            .select(UserRoleDO::getRoleId)
            .eq(UserRoleDO::getUserId, userId))
            .stream()
            .map(UserRoleDO::getRoleId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    }

    /**
     * 将目标角色 ID 中的非空项加入集合。
     *
     * @param roleIds 角色 ID 集合
     * @param targetRoleIds 目标角色 ID 集合
     */
    private void addRoleIds(Set<Long> roleIds, Collection<Long> targetRoleIds) {
        if (targetRoleIds == null) {
            return;
        }
        targetRoleIds.stream().filter(Objects::nonNull).forEach(roleIds::add);
    }
}

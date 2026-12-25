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
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.req.user.UserImportReq;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 解析用户导入涉及的当前角色与目标角色策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class UserImportRolePolicyLockTargetResolver implements RolePolicyLockTargetResolver {

    private final RoleMapper roleMapper;
    private final UserRoleMapper userRoleMapper;
    private final UserMapper userMapper;

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args.length == 0 || !(args[0] instanceof UserImportReq req)) {
            throw new IllegalArgumentException("用户导入角色策略锁参数无效");
        }
        UserImportPolicyLockSupport.ImportRows rows =
            UserImportPolicyLockSupport.loadRows(req.getImportKey());
        Set<Long> roleIds = new LinkedHashSet<>();
        if (!rows.usernames().isEmpty()) {
            List<Long> existingUserIds = userMapper.selectIdsByUsernames(rows.usernames());
            if (!existingUserIds.isEmpty()) {
                userRoleMapper.selectList(Wrappers.<UserRoleDO>lambdaQuery()
                    .select(UserRoleDO::getRoleId)
                    .in(UserRoleDO::getUserId, existingUserIds))
                    .stream()
                    .map(UserRoleDO::getRoleId)
                    .filter(Objects::nonNull)
                    .forEach(roleIds::add);
            }
        }
        if (!rows.roleNames().isEmpty()) {
            roleMapper.selectList(Wrappers.<RoleDO>lambdaQuery()
                .select(RoleDO::getId)
                .in(RoleDO::getName, rows.roleNames()))
                .stream()
                .map(RoleDO::getId)
                .filter(Objects::nonNull)
                .forEach(roleIds::add);
        }
        return roleIds;
    }

}

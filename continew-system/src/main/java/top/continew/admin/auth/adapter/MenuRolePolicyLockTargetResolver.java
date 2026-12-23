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
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 解析菜单删除涉及的受影响角色策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class MenuRolePolicyLockTargetResolver implements RolePolicyLockTargetResolver {

    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final TenantApi tenantApi;
    private final TenantExtensionProperties tenantExtensionProperties;

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args.length == 0 || !(args[0] instanceof Collection<?> values)) {
            throw new IllegalArgumentException("菜单角色策略锁参数无效");
        }
        List<Long> menuIds = values.stream()
            .filter(Long.class::isInstance)
            .map(Long.class::cast)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (menuIds.isEmpty()) {
            return List.of();
        }
        List<Long> cascadingMenuIds = new ArrayList<>(menuIds);
        List<Long> childMenuIds = menuMapper.lambdaQuery()
            .select(MenuDO::getId)
            .in(MenuDO::getParentId, menuIds)
            .list()
            .stream()
            .map(MenuDO::getId)
            .filter(Objects::nonNull)
            .toList();
        if (!childMenuIds.isEmpty()) {
            cascadingMenuIds.addAll(childMenuIds);
            cascadingMenuIds.addAll(this.resolveChildMenuIds(childMenuIds));
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (Long tenantId : this.listCleanupTenantIds()) {
            TenantUtils.execute(tenantId, () -> roleIds.addAll(roleMenuMapper.selectList(
                Wrappers.<RoleMenuDO>lambdaQuery()
                    .select(RoleMenuDO::getRoleId)
                    .in(RoleMenuDO::getMenuId, cascadingMenuIds))
                .stream()
                .map(RoleMenuDO::getRoleId)
                .filter(Objects::nonNull)
                .toList()));
        }
        return roleIds;
    }

    private List<Long> resolveChildMenuIds(List<Long> menuIds) {
        List<Long> childMenuIds = menuMapper.lambdaQuery()
            .select(MenuDO::getId)
            .in(MenuDO::getParentId, menuIds)
            .list()
            .stream()
            .map(MenuDO::getId)
            .filter(Objects::nonNull)
            .toList();
        if (childMenuIds.isEmpty()) {
            return List.of();
        }
        List<Long> allChildMenuIds = new ArrayList<>(childMenuIds);
        allChildMenuIds.addAll(this.resolveChildMenuIds(childMenuIds));
        return allChildMenuIds;
    }

    private List<Long> listCleanupTenantIds() {
        if (!TenantContextHolder.isTenantEnabled()) {
            List<Long> tenantIds = new ArrayList<>(1);
            tenantIds.add(null);
            return tenantIds;
        }
        Set<Long> tenantIds = new LinkedHashSet<>(tenantApi.listAllIds());
        Long defaultTenantId = tenantExtensionProperties.getDefaultTenantId();
        if (defaultTenantId != null) {
            tenantIds.add(defaultTenantId);
        }
        return new ArrayList<>(tenantIds);
    }
}

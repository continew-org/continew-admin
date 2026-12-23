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
import top.continew.admin.auth.support.MenuAwareRolePolicyLockTargetResolver;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.util.MenuPermissionChangeUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 解析菜单修改影响有效权限时涉及的受影响角色策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class MenuUpdateRolePolicyLockTargetResolver
    implements MenuAwareRolePolicyLockTargetResolver {

    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final TenantApi tenantApi;
    private final TenantExtensionProperties tenantExtensionProperties;

    @Override
    public Collection<Long> resolve(Object[] args) {
        return this.resolve(args, List.of());
    }

    @Override
    public Collection<Long> resolve(Object[] args, Collection<Long> resolvedMenuIds) {
        UpdateTarget target = this.resolveTarget(args);
        MenuDO oldMenu = menuMapper.selectById(target.menuId());
        if (!MenuPermissionChangeUtils.isPermissionAffecting(target.req(), oldMenu)) {
            return List.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        for (Long tenantId : this.listCleanupTenantIds()) {
            TenantUtils.execute(tenantId, () -> roleIds.addAll(roleMenuMapper.selectList(
                Wrappers.<RoleMenuDO>lambdaQuery()
                    .select(RoleMenuDO::getRoleId)
                    .eq(RoleMenuDO::getMenuId, target.menuId()))
                .stream()
                .map(RoleMenuDO::getRoleId)
                .filter(Objects::nonNull)
                .toList()));
        }
        return roleIds;
    }

    private UpdateTarget resolveTarget(Object[] args) {
        if (args == null || args.length < 2 || !(args[0] instanceof MenuReq req)
            || !(args[1] instanceof Long menuId)) {
            throw new IllegalArgumentException("菜单修改角色策略锁参数无效");
        }
        return new UpdateTarget(req, menuId);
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

    private record UpdateTarget(MenuReq req, Long menuId) {
    }
}

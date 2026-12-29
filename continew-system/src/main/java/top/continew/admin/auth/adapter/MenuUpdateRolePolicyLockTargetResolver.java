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
import top.continew.admin.auth.support.MenuAwareRolePolicyLockTargetResolver;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.util.MenuPermissionChangeUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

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
        List<Long> affectedRoleIds = roleMenuMapper.selectRoleIdsByMenuIdsAndTenantIds(
            List.of(target.menuId()), this.listCleanupTenantIds());
        if (affectedRoleIds == null) {
            return List.of();
        }
        Set<Long> roleIds = new LinkedHashSet<>();
        affectedRoleIds.stream().filter(Objects::nonNull).forEach(roleIds::add);
        return roleIds;
    }

    /**
     * 解析菜单更新策略锁所需的请求参数与菜单 ID。
     *
     * @param args 拦截器方法参数
     * @return 菜单更新锁目标
     */
    private UpdateTarget resolveTarget(Object[] args) {
        if (args == null || args.length < 2 || !(args[0] instanceof MenuReq req)
            || !(args[1] instanceof Long menuId)) {
            throw new IllegalArgumentException("菜单修改角色策略锁参数无效");
        }
        return new UpdateTarget(req, menuId);
    }

    /**
     * 列出需要联动刷新菜单权限的租户 ID。
     *
     * @return 租户 ID 列表
     */
    private List<Long> listCleanupTenantIds() {
        if (!TenantContextHolder.isTenantEnabled()) {
            return List.of();
        }
        Set<Long> tenantIds = new LinkedHashSet<>();
        List<Long> allTenantIds = tenantApi.listAllIds();
        if (allTenantIds != null) {
            allTenantIds.stream().filter(Objects::nonNull).forEach(tenantIds::add);
        }
        Long defaultTenantId = tenantExtensionProperties.getDefaultTenantId();
        if (defaultTenantId != null) {
            tenantIds.add(defaultTenantId);
        }
        return new ArrayList<>(tenantIds);
    }

    private record UpdateTarget(MenuReq req, Long menuId) {
    }
}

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
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.admin.system.util.MenuCascadeUtils;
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
public class MenuRolePolicyLockTargetResolver implements MenuAwareRolePolicyLockTargetResolver {

    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final TenantApi tenantApi;
    private final TenantExtensionProperties tenantExtensionProperties;

    @Override
    public Collection<Long> resolve(Object[] args) {
        List<Long> menuIds = this.resolveRootMenuIds(args);
        if (menuIds.isEmpty()) {
            return List.of();
        }
        return this.resolve(args,
            MenuCascadeUtils.resolveCascadingMenuIds(menuMapper, menuIds));
    }

    @Override
    public Collection<Long> resolve(Object[] args, Collection<Long> resolvedMenuIds) {
        this.resolveRootMenuIds(args);
        if (resolvedMenuIds == null || resolvedMenuIds.isEmpty()) {
            return List.of();
        }
        List<Long> cascadingMenuIds = resolvedMenuIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (cascadingMenuIds.isEmpty()) {
            return List.of();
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

    /**
     * 从拦截器参数中提取菜单 ID 集合并校验参数形态。
     *
     * @param args 拦截器方法参数
     * @return 去重后的菜单 ID 列表
     */
    private List<Long> resolveRootMenuIds(Object[] args) {
        if (args == null || args.length == 0 || !(args[0] instanceof Collection<?> values)) {
            throw new IllegalArgumentException("菜单角色策略锁参数无效");
        }
        return values.stream()
            .filter(Long.class::isInstance)
            .map(Long.class::cast)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
    }

    /**
     * 列出需要联动清理权限的租户 ID，未启用多租户时使用 null 占位。
     *
     * @return 租户 ID 列表
     */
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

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

package top.continew.admin.system.api;

import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.api.system.RoleMenuApi;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.starter.core.util.CollUtils;

import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 角色和菜单关联业务 API 实现
 *
 * @author Charles7c
 * @since 4.0.0
 */
@Service
@RequiredArgsConstructor
public class RoleMenuApiImpl implements RoleMenuApi {

    private final RoleMenuService baseService;
    private final RoleMapper roleMapper;

    @Override
    public Set<Long> listRoleIdByNotInMenuIds(List<Long> menuIds) {
        List<RoleMenuDO> roleMenus = baseService.lambdaQuery()
            .select(RoleMenuDO::getRoleId)
            .notIn(CollUtil.isNotEmpty(menuIds), RoleMenuDO::getMenuId, menuIds)
            .list();
        return CollUtils.mapToSet(roleMenus, RoleMenuDO::getRoleId);
    }

    @Override
    public List<Long> listMenuIdByRoleIds(List<Long> roleIds) {
        return baseService.listMenuIdByRoleIds(roleIds);
    }

    @Override
    public void deleteByNotInMenuIds(List<Long> menuIds) {
        baseService.lambdaUpdate()
            .notIn(CollUtil.isNotEmpty(menuIds), RoleMenuDO::getMenuId, menuIds)
            .remove();
    }

    @Override
    public Set<Long> deleteOverPackageMenusForNonSystemRoles(List<Long> menuIds) {
        Objects.requireNonNull(menuIds, "menuIds 不能为 null");
        List<Long> roleIds = roleMapper.lambdaQuery()
            .select(RoleDO::getId)
            .eq(RoleDO::getIsSystem, false)
            .list()
            .stream()
            .map(RoleDO::getId)
            .toList();
        if (CollUtil.isEmpty(roleIds)) {
            return CollUtil.newHashSet();
        }
        List<RoleMenuDO> overPackageMenus = baseService.lambdaQuery()
            .select(RoleMenuDO::getRoleId)
            .in(RoleMenuDO::getRoleId, roleIds)
            .notIn(CollUtil.isNotEmpty(menuIds), RoleMenuDO::getMenuId, menuIds)
            .list();
        Set<Long> affectedRoleIds = CollUtils.mapToSet(overPackageMenus, RoleMenuDO::getRoleId);
        if (CollUtil.isEmpty(affectedRoleIds)) {
            return affectedRoleIds;
        }
        baseService.lambdaUpdate()
            .in(RoleMenuDO::getRoleId, affectedRoleIds)
            .notIn(CollUtil.isNotEmpty(menuIds), RoleMenuDO::getMenuId, menuIds)
            .remove();
        return affectedRoleIds;
    }

    @Override
    public boolean add(List<Long> menuIds, Long roleId) {
        return baseService.add(menuIds, roleId);
    }
}

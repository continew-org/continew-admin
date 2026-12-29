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

package top.continew.admin.tenant.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.api.system.MenuApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.tenant.mapper.PackageMenuMapper;
import top.continew.admin.tenant.model.entity.PackageMenuDO;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.starter.core.util.CollUtils;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 套餐和菜单关联业务实现
 *
 * @author Charles7c
 * @since 4.0.0
 */
@Service
@RequiredArgsConstructor
public class PackageMenuServiceImpl implements PackageMenuService {

    private final PackageMenuMapper baseMapper;
    private final MenuApi menuApi;
    private final TenantExtensionProperties tenantExtensionProperties;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean add(List<Long> menuIds, Long packageId) {
        List<Long> validatedMenuIds = this.validateMenus(menuIds);
        // 检查是否有变更
        List<Long> existingMenuIds = baseMapper.lambdaQuery()
            .select(PackageMenuDO::getMenuId)
            .eq(PackageMenuDO::getPackageId, packageId)
            .list()
            .stream()
            .map(PackageMenuDO::getMenuId)
            .toList();
        if (CollUtil.isEmpty(CollUtil.disjunction(validatedMenuIds, existingMenuIds))) {
            return false;
        }
        // 删除原有关联，此后关联关系即视为已变更：置空撤销时没有新关联可插入，
        // 但数据库撤销已生效，须返回变更结果以触发租户角色的关联菜单同步
        baseMapper.lambdaUpdate().eq(PackageMenuDO::getPackageId, packageId).remove();
        // 保存最新关联
        List<PackageMenuDO> packageMenus =
            CollUtils.mapToList(validatedMenuIds, menuId -> new PackageMenuDO(packageId, menuId));
        if (CollUtil.isEmpty(packageMenus)) {
            return true;
        }
        return baseMapper.insertBatch(packageMenus);
    }

    /**
     * 校验并规范化套餐菜单 ID，拒绝空值、重复或未知菜单。
     *
     * @param menuIds 菜单 ID 集合
     * @return 去重排序后的菜单 ID 列表
     */
    private List<Long> validateMenus(List<Long> menuIds) {
        if (CollUtil.isEmpty(menuIds)) {
            return List.of();
        }
        AdminMessages.reject(menuIds.stream().anyMatch(ObjectUtil::isNull),
            "tenant.package.menuNull");
        Set<Long> requestedIds = new LinkedHashSet<>();
        AdminMessages.reject(menuIds.stream().anyMatch(menuId -> !requestedIds.add(menuId)),
            "tenant.package.menuDuplicate");
        List<Long> ignoreMenus =
            ObjectUtil.defaultIfNull(tenantExtensionProperties.getIgnoreMenus(),
                List.of());
        boolean containsIgnoredMenu = requestedIds.stream().anyMatch(ignoreMenus::contains);
        AdminMessages.reject(containsIgnoredMenu, "tenant.package.menuInvalid");
        List<Long> existingIds = ObjectUtil.defaultIfNull(menuApi.listExistingIds(requestedIds),
            List.of());
        AdminMessages.reject(!new HashSet<>(existingIds).containsAll(requestedIds),
            "tenant.package.menuInvalid");
        return List.copyOf(requestedIds);
    }

    @Override
    public List<Long> listMenuIdsByPackageId(Long packageId) {
        return baseMapper.lambdaQuery()
            .select(PackageMenuDO::getMenuId)
            .eq(PackageMenuDO::getPackageId, packageId)
            .list()
            .stream()
            .map(PackageMenuDO::getMenuId)
            .toList();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByMenuIds(List<Long> menuIds) {
        if (CollUtil.isEmpty(menuIds)) {
            return;
        }
        baseMapper.lambdaUpdate().in(PackageMenuDO::getMenuId, menuIds).remove();
    }
}

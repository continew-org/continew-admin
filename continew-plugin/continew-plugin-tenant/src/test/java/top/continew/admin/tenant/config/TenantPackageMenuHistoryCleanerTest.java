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

package top.continew.admin.tenant.config;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.tenant.model.entity.TenantDO;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.TenantService;

import java.util.List;

/**
 * 历史超套餐菜单授权清理启动器测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class TenantPackageMenuHistoryCleanerTest {

    @Test
    void shouldCleanPackageTenantsExceptDefault() {
        TenantService tenantService = mock(TenantService.class);
        PackageMenuService packageMenuService = mock(PackageMenuService.class);
        TenantExtensionProperties properties = new TenantExtensionProperties();
        TenantDO defaultTenant = tenant(0L, 1L);
        TenantDO packageTenant = tenant(10L, 5L);
        TenantDO noPackageTenant = tenant(20L, null);
        when(tenantService.list()).thenReturn(List.of(defaultTenant, packageTenant,
            noPackageTenant));
        List<Long> menuIds = List.of(100L);
        when(packageMenuService.listMenuIdsByPackageId(5L)).thenReturn(menuIds);

        new TenantPackageMenuHistoryCleaner(tenantService, packageMenuService, properties)
            .run(null);

        verify(tenantService).cleanupOverPackageRoleMenus(10L, menuIds);
        verify(tenantService, never()).cleanupOverPackageRoleMenus(eq(20L), anyList());
        verify(packageMenuService, never()).listMenuIdsByPackageId(1L);
    }

    @Test
    void shouldContinueWithRemainingTenantsWhenOneCleanupFails() {
        TenantService tenantService = mock(TenantService.class);
        PackageMenuService packageMenuService = mock(PackageMenuService.class);
        TenantExtensionProperties properties = new TenantExtensionProperties();
        TenantDO brokenTenant = tenant(10L, 5L);
        TenantDO healthyTenant = tenant(11L, 6L);
        when(tenantService.list()).thenReturn(List.of(brokenTenant, healthyTenant));
        List<Long> brokenMenuIds = List.of(100L);
        List<Long> healthyMenuIds = List.of(200L);
        when(packageMenuService.listMenuIdsByPackageId(5L)).thenReturn(brokenMenuIds);
        when(packageMenuService.listMenuIdsByPackageId(6L)).thenReturn(healthyMenuIds);
        doThrow(new IllegalStateException("bad tenant data")).when(tenantService)
            .cleanupOverPackageRoleMenus(any(), anyList());

        new TenantPackageMenuHistoryCleaner(tenantService, packageMenuService, properties)
            .run(null);

        verify(tenantService).cleanupOverPackageRoleMenus(11L, healthyMenuIds);
    }

    private TenantDO tenant(Long id, Long packageId) {
        TenantDO tenant = new TenantDO();
        tenant.setId(id);
        tenant.setPackageId(packageId);
        return tenant;
    }
}

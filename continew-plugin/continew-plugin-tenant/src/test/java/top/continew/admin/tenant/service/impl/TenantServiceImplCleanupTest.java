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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import me.ahoo.cosid.provider.IdGeneratorProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.common.api.system.RoleApi;
import top.continew.admin.common.api.system.RoleMenuApi;
import top.continew.admin.common.api.tenant.TenantDataApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.PackageService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.util.SpringUtils;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 历史超套餐菜单授权清理的会话收敛测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class TenantServiceImplCleanupTest {

    private static final long TENANT_ID = 10L;
    private static final List<Long> PACKAGE_MENU_IDS = List.of(100L, 200L);

    private RoleMenuApi roleMenuApi;
    private RoleApi roleApi;
    private TenantDataApi tenantDataApi;
    private PackageMenuService packageMenuService;
    private TenantServiceImpl tenantService;
    private MockedStatic<SpringUtils> springUtilsMock;

    @BeforeEach
    void setUp() {
        // 未启用租户时 TenantUtils.execute 直接执行业务体
        springUtilsMock = mockStatic(SpringUtils.class);
        roleMenuApi = mock(RoleMenuApi.class);
        roleApi = mock(RoleApi.class);
        when(roleApi.scheduleRoleUserContextRefresh(anyLong())).thenAnswer(invocation -> {
            Long roleId = invocation.getArgument(0);
            return Map.of(roleId, List.of(roleId + 100L));
        });
        tenantDataApi = mock(TenantDataApi.class);
        packageMenuService = mock(PackageMenuService.class);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBeansOfType(TenantDataApi.class))
                .thenReturn(Map.of("auth", tenantDataApi));
            tenantService = new TenantServiceImpl(mock(TenantExtensionProperties.class),
                mock(PackageService.class), packageMenuService, mock(IdGeneratorProvider.class),
                roleMenuApi, roleApi);
        }
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        springUtilsMock.close();
    }

    @Test
    void shouldRefreshAffectedRolesAndInvalidateSessions() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of(1L, 2L));
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);
        }

        verify(roleApi).scheduleRoleUserContextRefresh(1L);
        verify(roleApi).scheduleRoleUserContextRefresh(2L);
        verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
            Map.of(1L, List.of(101L)));
        verify(roleApi).refreshUserContexts(List.of(2L), TENANT_ID,
            Map.of(2L, List.of(102L)));
        verify(tenantDataApi).invalidateSessions();
    }

    @Test
    void shouldConvergeTenantAdminRoleAndInvalidateSessions() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of(1L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(9L);
        when(roleMenuApi.add(PACKAGE_MENU_IDS, 9L)).thenReturn(true);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);
        }

        verify(roleMenuApi).add(PACKAGE_MENU_IDS, 9L);
        verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
            Map.of(1L, List.of(101L)));
        verify(roleApi).refreshUserContexts(List.of(9L), TENANT_ID,
            Map.of(9L, List.of(109L)));
        verify(tenantDataApi).invalidateSessions();
    }

    @Test
    void shouldConvergeTenantAdminRoleWithoutNonSystemChanges() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of());
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(9L);
        when(roleMenuApi.add(PACKAGE_MENU_IDS, 9L)).thenReturn(true);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);
        }

        verify(roleApi).refreshUserContexts(List.of(9L), TENANT_ID,
            Map.of(9L, List.of(109L)));
        verify(tenantDataApi).invalidateSessions();
    }

    @Test
    void shouldIsolateRefreshFailuresAndKeepSessionInvalidationAfterCommit() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of(1L, 2L));
        doThrow(new IllegalStateException("refresh failed")).when(roleApi)
            .refreshUserContexts(List.of(1L), TENANT_ID, Map.of(1L, List.of(101L)));
        AtomicBoolean sessionsInvalidated = new AtomicBoolean();
        doAnswer(invocation -> {
            TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {

                    @Override
                    public void afterCommit() {
                        sessionsInvalidated.set(true);
                    }
                });
            return null;
        }).when(tenantDataApi).invalidateSessions();
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);

            assertThrows(IllegalStateException.class,
                TenantServiceImplCleanupTest::triggerAfterCommitCallbacks);

            // 单个角色刷新异常不阻断其余角色刷新、缓存失效与租户会话踢出回调
            verify(roleApi).refreshUserContexts(List.of(2L), TENANT_ID,
                Map.of(2L, List.of(102L)));
            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
            assertTrue(sessionsInvalidated.get());
        }
    }

    @Test
    void shouldKeepAllAfterCommitActionsWhenMultipleFail() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(new LinkedHashSet<>(List.of(1L, 2L)));
        RuntimeException refreshFailure = new IllegalStateException("refresh failed");
        RuntimeException refreshFailure2 = new IllegalStateException("refresh 2 failed");
        doThrow(refreshFailure).when(roleApi)
            .refreshUserContexts(List.of(1L), TENANT_ID, Map.of(1L, List.of(101L)));
        doThrow(refreshFailure2).when(roleApi)
            .refreshUserContexts(List.of(2L), TENANT_ID, Map.of(2L, List.of(102L)));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);
            RuntimeException thrown = assertThrows(RuntimeException.class,
                TenantServiceImplCleanupTest::triggerAfterCommitCallbacks);
            assertSame(refreshFailure, thrown);
            assertEquals(1, thrown.getSuppressed().length);
            assertSame(refreshFailure2, thrown.getSuppressed()[0]);
            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
        }
    }

    @Test
    void shouldKeepSessionsWhenNoRoleMenuChanged() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of());
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(9L);
        when(roleMenuApi.add(PACKAGE_MENU_IDS, 9L)).thenReturn(false);

        tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);

        verify(roleApi, never()).scheduleRoleUserContextRefresh(anyLong());
        verify(roleApi, never()).refreshUserContexts(any(), any(), any());
        verifyNoInteractions(tenantDataApi);
    }

    private static void triggerAfterCommitCallbacks() {
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit);
    }

    @Test
    void shouldConvergeEmptyPackageMenus() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(List.of())).thenReturn(Set.of());
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(9L);
        when(roleMenuApi.add(List.of(), 9L)).thenReturn(true);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, List.of());
        }

        verify(roleMenuApi).add(List.of(), 9L);
        verify(roleApi).refreshUserContexts(List.of(9L), TENANT_ID,
            Map.of(9L, List.of(109L)));
        verify(tenantDataApi).invalidateSessions();
    }

    @Test
    void shouldCleanNonSystemRolesWhenTenantAdminRoleMissing() {
        when(roleMenuApi.deleteOverPackageMenusForNonSystemRoles(PACKAGE_MENU_IDS))
            .thenReturn(Set.of(1L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(null);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.cleanupOverPackageRoleMenus(TENANT_ID, PACKAGE_MENU_IDS);
        }

        verify(roleMenuApi, never()).add(anyList(), anyLong());
        verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
            Map.of(1L, List.of(101L)));
        verify(tenantDataApi).invalidateSessions();
    }
}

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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import me.ahoo.cosid.provider.IdGeneratorProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.common.api.system.RoleApi;
import top.continew.admin.common.api.system.RoleMenuApi;
import top.continew.admin.common.api.tenant.TenantDataApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.tenant.mapper.TenantMapper;
import top.continew.admin.tenant.model.entity.TenantDO;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.PackageService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.util.SpringUtils;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 套餐菜单变更同步租户角色菜单的测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class TenantServiceImplUpdateTenantMenuTest {

    private static final long PACKAGE_ID = 5L;
    private static final long TENANT_ID = 10L;
    private static final long TENANT_ADMIN_ROLE_ID = 3L;
    private static final List<Long> NEW_MENU_IDS = List.of(100L, 200L);

    private RoleMenuApi roleMenuApi;
    private RoleApi roleApi;
    private TenantDataApi tenantDataApi;
    private TenantServiceImpl tenantService;
    private MockedStatic<SpringUtils> springUtilsMock;

    @BeforeEach
    void setUp() {
        // 租户启停配置取自 Spring 容器，未配置即视为未启用，TenantUtils.execute 直接执行业务体
        springUtilsMock = mockStatic(SpringUtils.class);
        roleMenuApi = mock(RoleMenuApi.class);
        roleApi = mock(RoleApi.class);
        when(roleApi.scheduleRoleUserContextRefresh(anyLong())).thenAnswer(invocation -> {
            Long roleId = invocation.getArgument(0);
            return Map.of(roleId, List.of(roleId + 100L));
        });
        tenantDataApi = mock(TenantDataApi.class);
        tenantService = buildService();
        TenantMapper tenantMapper = mock(TenantMapper.class);
        LambdaQueryChainWrapper<TenantDO> chain = mockChain();
        when(tenantMapper.lambdaQuery()).thenReturn(chain);
        TenantDO tenant = new TenantDO();
        tenant.setId(TENANT_ID);
        when(chain.list()).thenReturn(List.of(tenant));
        ReflectionTestUtils.setField(tenantService, "baseMapper", tenantMapper);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        springUtilsMock.close();
    }

    private TenantServiceImpl buildService() {
        // 构造期读取 Spring 上下文中的 TenantDataApi
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBeansOfType(TenantDataApi.class))
                .thenReturn(Map.of("tenantDataApi", tenantDataApi));
            return new TenantServiceImpl(mock(TenantExtensionProperties.class),
                mock(PackageService.class),
                mock(PackageMenuService.class),
                mock(IdGeneratorProvider.class),
                roleMenuApi,
                roleApi);
        }
    }

    @SuppressWarnings("unchecked")
    private static LambdaQueryChainWrapper<TenantDO> mockChain() {
        LambdaQueryChainWrapper<TenantDO> chain = mock(LambdaQueryChainWrapper.class);
        when(chain.select(any(SFunction.class))).thenReturn(chain);
        when(chain.eq(any(SFunction.class), any())).thenReturn(chain);
        return chain;
    }

    @Test
    void shouldQueryAffectedRolesBeforeDeletingMenus() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of(1L, 2L));
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);
        }

        // 查询受影响角色与删除旧菜单的执行顺序
        InOrder inOrder = inOrder(roleMenuApi);
        inOrder.verify(roleMenuApi).listRoleIdByNotInMenuIds(NEW_MENU_IDS);
        inOrder.verify(roleMenuApi).deleteByNotInMenuIds(NEW_MENU_IDS);
        // 删除前查出的受影响角色全部完成在线刷新
        verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
            Map.of(1L, List.of(101L)));
        verify(roleApi).refreshUserContexts(List.of(2L), TENANT_ID,
            Map.of(2L, List.of(102L)));
    }

    @Test
    void shouldRefreshTenantAdminRoleWithNewMenus() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of());
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode()))
            .thenReturn(TENANT_ADMIN_ROLE_ID);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);
        }

        verify(roleMenuApi).add(NEW_MENU_IDS, TENANT_ADMIN_ROLE_ID);
        // 租户管理员角色持有新套餐菜单，在线上下文同步刷新
        verify(roleApi).scheduleRoleUserContextRefresh(TENANT_ADMIN_ROLE_ID);
        verify(roleApi).refreshUserContexts(List.of(TENANT_ADMIN_ROLE_ID), TENANT_ID,
            Map.of(TENANT_ADMIN_ROLE_ID, List.of(TENANT_ADMIN_ROLE_ID + 100L)));
    }

    @Test
    void shouldDeferCacheEvictionAndRefreshUntilAfterCommit() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of(1L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode()))
            .thenReturn(TENANT_ADMIN_ROLE_ID);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);

            assertFalse(TransactionSynchronizationManager.getSynchronizations().isEmpty());
            cacheUtils.verifyNoInteractions();
            verify(roleApi, never()).refreshUserContexts(any(), any(), any());

            triggerAfterCommitCallbacks();

            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
            verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
                Map.of(1L, List.of(101L)));
            verify(roleApi).refreshUserContexts(List.of(TENANT_ADMIN_ROLE_ID), TENANT_ID,
                Map.of(TENANT_ADMIN_ROLE_ID, List.of(TENANT_ADMIN_ROLE_ID + 100L)));
        }
    }

    @Test
    void shouldRefreshRemainingRolesWhenOneRoleFailsAfterCommit() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of(1L, 2L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode()))
            .thenReturn(TENANT_ADMIN_ROLE_ID);
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        doThrow(refreshFailure).when(roleApi)
            .refreshUserContexts(List.of(1L), TENANT_ID, Map.of(1L, List.of(101L)));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);

            cacheUtils.verifyNoInteractions();
            RuntimeException thrown = assertThrows(RuntimeException.class,
                TenantServiceImplUpdateTenantMenuTest::triggerAfterCommitCallbacks);
            assertSame(refreshFailure, thrown);

            // 缓存失效与其余角色刷新不受前序刷新异常影响
            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
            verify(roleApi).refreshUserContexts(List.of(2L), TENANT_ID,
                Map.of(2L, List.of(102L)));
            verify(roleApi).refreshUserContexts(List.of(TENANT_ADMIN_ROLE_ID), TENANT_ID,
                Map.of(TENANT_ADMIN_ROLE_ID, List.of(TENANT_ADMIN_ROLE_ID + 100L)));
        }
    }

    @Test
    void shouldPreserveCacheFailureAndStillRefreshRoles() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of(1L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode()))
            .thenReturn(TENANT_ADMIN_ROLE_ID);
        IllegalStateException cacheFailure = new IllegalStateException("cache unavailable");
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        doThrow(refreshFailure).when(roleApi)
            .refreshUserContexts(List.of(1L), TENANT_ID, Map.of(1L, List.of(101L)));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            cacheUtils.when(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX))
                .thenThrow(cacheFailure);
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);

            cacheUtils.verifyNoInteractions();
            RuntimeException thrown = assertThrows(RuntimeException.class,
                TenantServiceImplUpdateTenantMenuTest::triggerAfterCommitCallbacks);
            assertSame(cacheFailure, thrown);
            assertEquals(1, thrown.getSuppressed().length);
            assertSame(refreshFailure, thrown.getSuppressed()[0]);
            verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
                Map.of(1L, List.of(101L)));
            verify(roleApi).refreshUserContexts(List.of(TENANT_ADMIN_ROLE_ID), TENANT_ID,
                Map.of(TENANT_ADMIN_ROLE_ID, List.of(TENANT_ADMIN_ROLE_ID + 100L)));
        }
    }

    private static void triggerAfterCommitCallbacks() {
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit);
    }

    @Test
    void shouldRefreshTenantAdminRoleOnceWhenAlsoAffectedByMenuDeletion() {
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS))
            .thenReturn(Set.of(TENANT_ADMIN_ROLE_ID, 1L));
        when(roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode()))
            .thenReturn(TENANT_ADMIN_ROLE_ID);
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);
        }

        verify(roleApi, times(1)).scheduleRoleUserContextRefresh(TENANT_ADMIN_ROLE_ID);
        verify(roleApi).scheduleRoleUserContextRefresh(1L);
        verify(roleApi, times(1)).refreshUserContexts(List.of(TENANT_ADMIN_ROLE_ID),
            TENANT_ID, Map.of(TENANT_ADMIN_ROLE_ID, List.of(TENANT_ADMIN_ROLE_ID + 100L)));
        verify(roleApi).refreshUserContexts(List.of(1L), TENANT_ID,
            Map.of(1L, List.of(101L)));
    }

    @Test
    void shouldContinueOtherTenantsAndMenuCallbacksWhenFirstTenantKickoutFails() {
        TenantMapper tenantMapper = mock(TenantMapper.class);
        LambdaQueryChainWrapper<TenantDO> chain = mockChain();
        when(tenantMapper.lambdaQuery()).thenReturn(chain);
        TenantDO firstTenant = new TenantDO();
        firstTenant.setId(10L);
        TenantDO secondTenant = new TenantDO();
        secondTenant.setId(20L);
        when(chain.list()).thenReturn(List.of(firstTenant, secondTenant));
        ReflectionTestUtils.setField(tenantService, "baseMapper", tenantMapper);
        when(roleMenuApi.listRoleIdByNotInMenuIds(NEW_MENU_IDS)).thenReturn(Set.of(1L));
        IllegalStateException kickoutFailure = new IllegalStateException("kickout failed");
        AtomicInteger invalidateCalls = new AtomicInteger();
        AtomicBoolean secondTenantKicked = new AtomicBoolean();
        doAnswer(invocation -> {
            int call = invalidateCalls.incrementAndGet();
            TransactionUtils.afterCommitEach(List.of(() -> {
                if (call == 1) {
                    throw kickoutFailure;
                }
                secondTenantKicked.set(true);
            }));
            return null;
        }).when(tenantDataApi).invalidateSessions();

        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.invalidateSessionsByPackageId(PACKAGE_ID);
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                TenantServiceImplUpdateTenantMenuTest::triggerAfterCommitCallbacks);
            assertSame(kickoutFailure, thrown);
            assertTrue(secondTenantKicked.get());
            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
            verify(roleApi, times(2)).refreshUserContexts(eq(List.of(1L)), anyLong(),
                eq(Map.of(1L, List.of(101L))));
            verify(roleApi).refreshUserContexts(List.of(1L), 10L, Map.of(1L, List.of(101L)));
            verify(roleApi).refreshUserContexts(List.of(1L), 20L, Map.of(1L, List.of(101L)));
        }
    }

    @Test
    void shouldSkipWhenPackageHasNoTenant() {
        TenantMapper tenantMapper = mock(TenantMapper.class);
        LambdaQueryChainWrapper<TenantDO> chain = mockChain();
        when(tenantMapper.lambdaQuery()).thenReturn(chain);
        when(chain.list()).thenReturn(List.of());
        ReflectionTestUtils.setField(tenantService, "baseMapper", tenantMapper);

        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            tenantService.updateTenantMenu(NEW_MENU_IDS, PACKAGE_ID);
        }

        verify(roleMenuApi, never()).deleteByNotInMenuIds(NEW_MENU_IDS);
        verify(roleMenuApi, never()).listRoleIdByNotInMenuIds(NEW_MENU_IDS);
    }
}

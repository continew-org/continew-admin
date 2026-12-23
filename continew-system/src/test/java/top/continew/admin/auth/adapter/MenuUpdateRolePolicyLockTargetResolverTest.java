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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.util.Arrays;
import java.util.List;

/**
 * 菜单修改角色策略锁目标解析测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuUpdateRolePolicyLockTargetResolverTest {

    @Test
    void shouldResolveRolesWhenPermissionChanges() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        req.setPermission("system:new");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        when(tenantApi.listAllIds()).thenReturn(List.of(1L, 2L));
        when(roleMenuMapper.selectRoleIdsByMenuIdsAndTenantIds(List.of(10L),
            List.of(1L, 2L, 0L))).thenReturn(List.of(7L, 8L));
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());
        Object[] args = {req, 10L};
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(true);

            assertThat(resolver.resolve(args, List.of(10L))).containsExactly(7L, 8L);
            verify(roleMenuMapper).selectRoleIdsByMenuIdsAndTenantIds(List.of(10L),
                List.of(1L, 2L, 0L));
        }
    }

    @Test
    void shouldDeduplicateTenantAndRoleIdsInSingleBatchQuery() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        req.setPermission("system:new");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        when(tenantApi.listAllIds()).thenReturn(Arrays.asList(1L, 2L, 1L, null));
        when(roleMenuMapper.selectRoleIdsByMenuIdsAndTenantIds(List.of(10L),
            List.of(1L, 2L, 0L))).thenReturn(Arrays.asList(7L, 8L, 7L, null));
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(true);

            assertThat(resolver.resolve(new Object[] {req, 10L})).containsExactly(7L, 8L);
            verify(roleMenuMapper).selectRoleIdsByMenuIdsAndTenantIds(List.of(10L),
                List.of(1L, 2L, 0L));
        }
    }

    @Test
    void shouldResolveRolesWhenStatusChanges() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        req.setPermission("system:list");
        req.setStatus(DisEnableStatusEnum.DISABLE);
        when(roleMenuMapper.selectRoleIdsByMenuIdsAndTenantIds(List.of(10L), List.of()))
            .thenReturn(List.of(7L));
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper,
                mock(TenantApi.class), new TenantExtensionProperties());
        Object[] args = {req, 10L};
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(false);

            assertThat(resolver.resolve(args)).containsExactly(7L);
            verify(roleMenuMapper).selectRoleIdsByMenuIdsAndTenantIds(List.of(10L),
                List.of());
        }
    }

    @Test
    void shouldSkipRoleLookupWhenPermissionUnchanged() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        req.setPermission("system:list");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());
        Object[] args = {req, 10L};

        assertThat(resolver.resolve(args, List.of(10L))).isEmpty();
        verifyNoInteractions(roleMenuMapper, tenantApi);
    }

    @Test
    void shouldSkipRoleLookupWhenNullablePermissionAndStatusAreOmitted() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());

        assertThat(resolver.resolve(new Object[] {req, 10L})).isEmpty();
        verifyNoInteractions(roleMenuMapper, tenantApi);
    }

    @Test
    void shouldResolveRolesWhenPermissionIsExplicitlyCleared() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        MenuDO oldMenu = new MenuDO();
        oldMenu.setId(10L);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        when(menuMapper.selectById(10L)).thenReturn(oldMenu);
        MenuReq req = new MenuReq();
        req.setPermission("");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        when(roleMenuMapper.selectRoleIdsByMenuIdsAndTenantIds(List.of(10L), List.of()))
            .thenReturn(List.of(7L));
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper,
                mock(TenantApi.class), new TenantExtensionProperties());
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(false);

            assertThat(resolver.resolve(new Object[] {req, 10L})).containsExactly(7L);
        }
    }

    @Test
    void shouldRejectInvalidArguments() {
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(mock(MenuMapper.class),
                mock(RoleMenuMapper.class), mock(TenantApi.class),
                new TenantExtensionProperties());
        Object[] missingIdArgs = {new MenuReq()};
        Object[] invalidReqArgs = {"bad", 10L};

        assertThatThrownBy(() -> resolver.resolve(missingIdArgs))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(invalidReqArgs))
            .isInstanceOf(IllegalArgumentException.class);
    }

}

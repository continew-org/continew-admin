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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;

/**
 * 菜单修改角色策略锁目标解析测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuUpdateRolePolicyLockTargetResolverTest {

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            RoleMenuDO.class.getName()), RoleMenuDO.class);
    }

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
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu(7L)),
            List.of(roleMenu(8L)), List.of());
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());
        Object[] args = new Object[] {req, 10L};
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class);
            MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            assertThat(resolver.resolve(args, List.of(10L))).containsExactly(7L, 8L);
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
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu(7L)));
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(menuMapper, roleMenuMapper,
                mock(TenantApi.class), new TenantExtensionProperties());
        Object[] args = new Object[] {req, 10L};
        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class);
            MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            assertThat(resolver.resolve(args)).containsExactly(7L);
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
        Object[] args = new Object[] {req, 10L};

        assertThat(resolver.resolve(args, List.of(10L))).isEmpty();
        verifyNoInteractions(roleMenuMapper, tenantApi);
    }

    @Test
    void shouldRejectInvalidArguments() {
        MenuUpdateRolePolicyLockTargetResolver resolver =
            new MenuUpdateRolePolicyLockTargetResolver(mock(MenuMapper.class),
                mock(RoleMenuMapper.class), mock(TenantApi.class),
                new TenantExtensionProperties());
        Object[] missingIdArgs = new Object[] {new MenuReq()};
        Object[] invalidReqArgs = new Object[] {"bad", 10L};

        assertThatThrownBy(() -> resolver.resolve(missingIdArgs))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(invalidReqArgs))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static RoleMenuDO roleMenu(Long roleId) {
        RoleMenuDO roleMenu = new RoleMenuDO();
        roleMenu.setRoleId(roleId);
        return roleMenu;
    }
}

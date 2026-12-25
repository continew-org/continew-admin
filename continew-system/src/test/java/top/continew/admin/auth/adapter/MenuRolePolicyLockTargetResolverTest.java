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
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.Collection;
import java.util.List;

/**
 * 菜单删除角色策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuRolePolicyLockTargetResolverTest {

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            RoleMenuDO.class.getName()), RoleMenuDO.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldResolveCascadingMenuRolesAcrossCleanupTenants() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        TenantExtensionProperties properties = new TenantExtensionProperties();
        LambdaQueryChainWrapper<MenuDO> chain = mock(LambdaQueryChainWrapper.class);
        when(menuMapper.lambdaQuery()).thenReturn(chain);
        when(chain.select(any(SFunction.class), any(SFunction.class))).thenReturn(chain);
        when(chain.in(any(SFunction.class), anyCollection())).thenReturn(chain);
        when(chain.list()).thenReturn(List.of(menu(2L)), List.of(menu(3L)), List.of());
        when(tenantApi.listAllIds()).thenReturn(List.of(1L, 2L));
        RoleMenuDO roleMenu1 = roleMenu(7L);
        RoleMenuDO roleMenu2 = roleMenu(8L);
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu1),
            List.of(roleMenu2), List.of());
        MenuRolePolicyLockTargetResolver resolver =
            new MenuRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                properties);

        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class);
            MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            Collection<Long> roleIds = resolver.resolve(new Object[] {List.of(10L, 10L)});

            assertThat(roleIds).containsExactly(7L, 8L);
            ArgumentCaptor<Collection<?>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
            verify(chain, times(3)).in(any(SFunction.class), idsCaptor.capture());
            assertThat(idsCaptor.getAllValues()).containsExactly(List.of(10L), List.of(2L),
                List.of(3L));
            tenantUtils.verify(() -> TenantUtils.execute(any(), any(Runnable.class)),
                times(3));
        }
    }

    @Test
    void shouldResolveWhenTenantDisabled() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        @SuppressWarnings("unchecked")
        LambdaQueryChainWrapper<MenuDO> chain = mock(LambdaQueryChainWrapper.class);
        when(menuMapper.lambdaQuery()).thenReturn(chain);
        when(chain.select(any(SFunction.class), any(SFunction.class))).thenReturn(chain);
        when(chain.in(any(SFunction.class), anyCollection())).thenReturn(chain);
        when(chain.list()).thenReturn(List.of());
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu(9L)));
        MenuRolePolicyLockTargetResolver resolver =
            new MenuRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());

        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class);
            MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            assertThat(resolver.resolve(new Object[] {List.of(10L)})).containsExactly(9L);
            verifyNoInteractions(tenantApi);
        }
    }

    @Test
    void shouldReuseResolvedMenuIdsWithoutCascadingMenuQueries() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        when(roleMenuMapper.selectList(any())).thenReturn(List.of(roleMenu(9L)));
        MenuRolePolicyLockTargetResolver resolver =
            new MenuRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());

        try (MockedStatic<TenantContextHolder> tenantContext =
            mockStatic(TenantContextHolder.class);
            MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            assertThat(resolver.resolve(new Object[] {List.of(10L)},
                List.of(10L, 2L, 3L))).containsExactly(9L);
            assertThat(resolver.resolve(new Object[] {List.of(10L)}, List.of())).isEmpty();
            @SuppressWarnings("unchecked")
            ArgumentCaptor<Wrapper<RoleMenuDO>> wrapperCaptor =
                ArgumentCaptor.forClass(Wrapper.class);
            verify(roleMenuMapper, times(1)).selectList(wrapperCaptor.capture());
            Wrapper<RoleMenuDO> wrapper = wrapperCaptor.getValue();
            assertThat(wrapper.getSqlSegment()).contains("menu_id");
            assertThat(((AbstractWrapper<?, ?, ?>) wrapper).getParamNameValuePairs().values())
                .containsExactlyInAnyOrder(10L, 2L, 3L);
            verifyNoInteractions(menuMapper);
        }
    }

    @Test
    void shouldSkipQueriesWhenMenuIdsEmpty() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuRolePolicyLockTargetResolver resolver =
            new MenuRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());

        assertThat(resolver.resolve(new Object[] {List.of()})).isEmpty();
        verifyNoInteractions(menuMapper, roleMenuMapper, tenantApi);
    }

    @Test
    void shouldRejectInvalidArguments() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        RoleMenuMapper roleMenuMapper = mock(RoleMenuMapper.class);
        TenantApi tenantApi = mock(TenantApi.class);
        MenuRolePolicyLockTargetResolver resolver =
            new MenuRolePolicyLockTargetResolver(menuMapper, roleMenuMapper, tenantApi,
                new TenantExtensionProperties());

        assertThatThrownBy(() -> resolver.resolve(new Object[0]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {"bad"}))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(menuMapper, roleMenuMapper, tenantApi);
    }

    private static MenuDO menu(Long id) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        return menu;
    }

    private static RoleMenuDO roleMenu(Long roleId) {
        RoleMenuDO roleMenu = new RoleMenuDO();
        roleMenu.setRoleId(roleId);
        return roleMenu;
    }
}

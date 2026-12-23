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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.junit.jupiter.api.Test;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * 菜单级策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuPolicyLockTargetResolversTest {

    @Test
    @SuppressWarnings("unchecked")
    void shouldResolveCascadingMenuIdsForMenuDelete() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        LambdaQueryChainWrapper<MenuDO> chain = mock(LambdaQueryChainWrapper.class);
        when(menuMapper.lambdaQuery()).thenReturn(chain);
        when(chain.select(any(SFunction.class))).thenReturn(chain);
        when(chain.in(any(SFunction.class), anyCollection())).thenReturn(chain);
        when(chain.list()).thenReturn(List.of(menu(2L)), List.of(menu(3L)), List.of());
        MenuDeletePolicyLockTargetResolver resolver =
            new MenuDeletePolicyLockTargetResolver(menuMapper);

        Collection<Long> menuIds = resolver.resolve(new Object[] {Arrays.asList(1L, 1L, null)});

        assertThat(menuIds).containsExactly(1L, 2L, 3L);
        verify(chain, times(3)).in(any(SFunction.class), anyCollection());
    }

    @Test
    void shouldSkipMenuQueriesWhenMenuDeleteIdsEmpty() {
        MenuMapper menuMapper = mock(MenuMapper.class);
        MenuDeletePolicyLockTargetResolver resolver =
            new MenuDeletePolicyLockTargetResolver(menuMapper);

        assertThat(resolver.resolve(new Object[] {List.of("bad")})).isEmpty();
        verifyNoInteractions(menuMapper);
    }

    @Test
    void shouldRejectInvalidMenuDeleteArguments() {
        MenuDeletePolicyLockTargetResolver resolver =
            new MenuDeletePolicyLockTargetResolver(mock(MenuMapper.class));

        assertThatThrownBy(() -> resolver.resolve(new Object[0]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {"bad"}))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldResolveDistinctMenuIdsForRolePermissionUpdate() {
        RolePermissionUpdateReq req = new RolePermissionUpdateReq();
        req.setMenuIds(Arrays.asList(2L, null, 1L, 2L));
        RolePermissionMenuPolicyLockTargetResolver resolver =
            new RolePermissionMenuPolicyLockTargetResolver();

        assertThat(resolver.resolve(new Object[] {9L, req})).containsExactly(2L, 1L);
    }

    @Test
    void shouldSkipWhenRolePermissionMenuIdsMissing() {
        RolePermissionUpdateReq req = new RolePermissionUpdateReq();
        RolePermissionMenuPolicyLockTargetResolver resolver =
            new RolePermissionMenuPolicyLockTargetResolver();

        assertThat(resolver.resolve(new Object[] {9L, req})).isEmpty();
    }

    @Test
    void shouldRejectInvalidRolePermissionArguments() {
        RolePermissionMenuPolicyLockTargetResolver resolver =
            new RolePermissionMenuPolicyLockTargetResolver();
        RolePermissionUpdateReq req = new RolePermissionUpdateReq();

        assertThatThrownBy(() -> resolver.resolve(new Object[] {9L}))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {"bad", req}))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {9L, "bad"}))
            .isInstanceOf(IllegalArgumentException.class);
    }

    private static MenuDO menu(Long id) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        return menu;
    }
}

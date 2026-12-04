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

package top.continew.admin.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.model.entity.RoleMenuDO;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 角色菜单关联按菜单 ID 查询与删除的测试。
 *
 * <p>空列表是危险的删除条件：不做空值短路时 {@code in()} 无参数或生成无条件的删除语句，
 * 菜单删除的关联清理会波及全部授权数据。</p>
 *
 * @author zhang kai
 * @since 5.0.0
 */
class RoleMenuServiceImplDeleteByMenuIdsTest {

    private static final long MENU_ID_A = 101L;
    private static final long MENU_ID_B = 102L;

    private RoleMenuServiceImpl roleMenuService;
    private RoleMenuMapper baseMapper;

    @BeforeEach
    void setUp() {
        baseMapper = mock(RoleMenuMapper.class);
        roleMenuService = new RoleMenuServiceImpl();
        ReflectionTestUtils.setField(roleMenuService, "baseMapper", baseMapper);
    }

    @Test
    void shouldDeleteByMenuIds() {
        LambdaUpdateChainWrapper<RoleMenuDO> updateChain = mock(LambdaUpdateChainWrapper.class);
        doReturn(updateChain).when(baseMapper).lambdaUpdate();
        doReturn(updateChain).when(updateChain).in(any(SFunction.class), any(Collection.class));

        roleMenuService.deleteByMenuIds(List.of(MENU_ID_A, MENU_ID_B));

        // 只验证 remove() 无法防住条件缺失的无条件删除，须确认 in 收到的正是传入的菜单 ID 集合
        ArgumentCaptor<Collection<?>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(updateChain).in(any(SFunction.class), idsCaptor.capture());
        assertEquals(Set.of(MENU_ID_A, MENU_ID_B), new HashSet<>(idsCaptor.getValue()));
        verify(updateChain).remove();
    }

    @Test
    void shouldSkipDeleteWhenMenuIdsEmpty() {
        roleMenuService.deleteByMenuIds(List.of());

        verify(baseMapper, never()).lambdaUpdate();
    }

    @Test
    void shouldListRoleIdsByMenuIds() {
        LambdaQueryChainWrapper<RoleMenuDO> queryChain = mock(LambdaQueryChainWrapper.class);
        doReturn(queryChain).when(baseMapper).lambdaQuery();
        doReturn(queryChain).when(queryChain).select(any(SFunction.class));
        doReturn(queryChain).when(queryChain).in(any(SFunction.class), any(Collection.class));
        when(queryChain.list())
            .thenReturn(List.of(new RoleMenuDO(3L, MENU_ID_A), new RoleMenuDO(3L, MENU_ID_B),
                new RoleMenuDO(5L, MENU_ID_A)));

        Set<Long> roleIds = roleMenuService.listRoleIdByMenuIds(List.of(MENU_ID_A, MENU_ID_B));

        assertEquals(Set.of(3L, 5L), roleIds);
    }

    @Test
    void shouldReturnEmptyRoleIdsWhenMenuIdsEmpty() {
        Set<Long> roleIds = roleMenuService.listRoleIdByMenuIds(List.of());

        assertTrue(roleIds.isEmpty());
        verify(baseMapper, never()).lambdaQuery();
    }
}

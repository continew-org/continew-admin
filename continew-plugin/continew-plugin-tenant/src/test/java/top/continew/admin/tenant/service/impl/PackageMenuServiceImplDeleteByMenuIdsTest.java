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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.common.api.system.MenuApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.tenant.mapper.PackageMenuMapper;
import top.continew.admin.tenant.model.entity.PackageMenuDO;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 套餐菜单关联按菜单 ID 删除的测试。
 *
 * <p>空列表是危险的删除条件：不做空值短路时 {@code in()} 无参数或生成无条件的删除语句，
 * 菜单删除的关联清理会波及全部套餐授权数据。</p>
 *
 * @author zhang kai
 * @since 5.0.0
 */
class PackageMenuServiceImplDeleteByMenuIdsTest {

    private static final long MENU_ID_A = 201L;
    private static final long MENU_ID_B = 202L;

    private PackageMenuMapper baseMapper;
    private PackageMenuServiceImpl packageMenuService;

    @BeforeEach
    void setUp() {
        baseMapper = mock(PackageMenuMapper.class);
        packageMenuService = new PackageMenuServiceImpl(baseMapper, mock(MenuApi.class),
            new TenantExtensionProperties());
    }

    @Test
    void shouldDeleteByMenuIds() {
        LambdaUpdateChainWrapper<PackageMenuDO> updateChain = mock(LambdaUpdateChainWrapper.class);
        doReturn(updateChain).when(baseMapper).lambdaUpdate();
        doReturn(updateChain).when(updateChain).in(any(SFunction.class), any(Collection.class));

        packageMenuService.deleteByMenuIds(List.of(MENU_ID_A, MENU_ID_B));

        // 只验证 remove() 无法防住条件缺失的无条件删除，须确认 in 收到的正是传入的菜单 ID 集合
        ArgumentCaptor<Collection<?>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(updateChain).in(any(SFunction.class), idsCaptor.capture());
        assertEquals(Set.of(MENU_ID_A, MENU_ID_B), new HashSet<>(idsCaptor.getValue()));
        verify(updateChain).remove();
    }

    @Test
    void shouldSkipDeleteWhenMenuIdsEmpty() {
        packageMenuService.deleteByMenuIds(List.of());

        verify(baseMapper, never()).lambdaUpdate();
    }
}

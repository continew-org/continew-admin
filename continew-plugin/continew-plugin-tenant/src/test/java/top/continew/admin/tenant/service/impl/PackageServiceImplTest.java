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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.tenant.mapper.PackageMapper;
import top.continew.admin.tenant.model.entity.PackageDO;
import top.continew.admin.tenant.model.req.PackageReq;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.TenantService;
import top.continew.admin.tenant.support.ValidatorStubSupport;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;

import java.util.List;

/**
 * 套餐业务实现单元测试。
 *
 * <p>覆盖新增与更新时的名称重复校验、菜单关联保存联动、删除保护
 * （存在关联租户的套餐不允许删除）与状态检查。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class PackageServiceImplTest {

    private static final long PACKAGE_ID = 8L;

    private PackageMapper packageMapper;
    private PackageMenuService packageMenuService;
    private TenantService tenantService;
    private PackageServiceImpl packageService;
    private MockedStatic<SpringUtil> springUtilMock;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            PackageDO.class.getName()), PackageDO.class);
        springUtilMock = mockStatic(SpringUtil.class);
        ValidatorStubSupport.stubJakartaValidator(springUtilMock);
        packageMapper = mock(PackageMapper.class);
        packageMenuService = mock(PackageMenuService.class);
        tenantService = mock(TenantService.class);
        packageService = spy(new PackageServiceImpl(packageMenuService));
        ReflectionTestUtils.setField(packageService, "tenantService", tenantService);
        ReflectionTestUtils.setField(packageService, "baseMapper", packageMapper);
    }

    @AfterEach
    void tearDown() {
        springUtilMock.close();
    }

    @Test
    void shouldCreatePackageAndSaveMenuRelations() {
        stubExistsQuery(false);
        stubInsertPackage(66L);
        ReflectionTestUtils.setField(packageService, "entityClass", PackageDO.class);

        Long id = packageService.create(reqOf(List.of(1L, 2L)));

        assertEquals(66L, id);
        verify(packageMenuService).add(List.of(1L, 2L), 66L);
    }

    @Test
    void shouldPropagateMenuValidationFailureAfterPackageInsert() {
        stubExistsQuery(false);
        stubInsertPackage(66L);
        ReflectionTestUtils.setField(packageService, "entityClass", PackageDO.class);
        doThrow(new BadRequestException("套餐菜单不能包含重复菜单")).when(packageMenuService)
            .add(List.of(1L, 1L), 66L);

        PackageReq req = reqOf(List.of(1L, 1L));
        BadRequestException exception =
            assertThrows(BadRequestException.class, () -> packageService.create(req));

        assertEquals("套餐菜单不能包含重复菜单", exception.getMessage());
        verify(packageMapper).insert(any(PackageDO.class));
        verify(packageMenuService).add(List.of(1L, 1L), 66L);
    }

    @Test
    void shouldRejectDuplicateNameOnCreate() {
        stubExistsQuery(true);
        PackageReq req = reqOf(List.of(1L));

        BusinessException exception = assertThrows(BusinessException.class, () -> packageService
            .create(req));

        assertEquals("名称为 [测试套餐] 的套餐已存在", exception.getMessage());
    }

    @Test
    void shouldSyncTenantMenusWhenMenuRelationsChangedOnUpdate() {
        stubExistsQuery(false);
        stubExistingPackage();
        doReturn(true).when(packageMenuService).add(List.of(1L, 2L), PACKAGE_ID);

        packageService.update(reqOf(List.of(1L, 2L)), PACKAGE_ID);

        InOrder inOrder = inOrder(tenantService);
        inOrder.verify(tenantService).invalidateSessionsByPackageId(PACKAGE_ID);
        inOrder.verify(tenantService).updateTenantMenu(List.of(1L, 2L), PACKAGE_ID);
    }

    private void stubExistingPackage() {
        PackageDO entity = new PackageDO();
        entity.setId(PACKAGE_ID);
        doReturn(entity).when(packageService).getById(PACKAGE_ID);
    }

    @Test
    void shouldNotSyncTenantsWhenUpdateMenuValidationFails() {
        stubExistsQuery(false);
        stubExistingPackage();
        doThrow(new BadRequestException("菜单包含不存在或不允许分配的菜单")).when(packageMenuService)
            .add(List.of(1L, 999L), PACKAGE_ID);

        PackageReq req = reqOf(List.of(1L, 999L));
        assertThrows(BadRequestException.class, () -> packageService.update(req, PACKAGE_ID));

        verify(tenantService, never()).invalidateSessionsByPackageId(any());
        verify(tenantService, never()).updateTenantMenu(any(), any());
    }

    @Test
    void shouldSkipTenantMenuSyncWhenMenuRelationsUnchanged() {
        stubExistsQuery(false);
        stubExistingPackage();
        doReturn(false).when(packageMenuService).add(List.of(1L, 2L), PACKAGE_ID);

        packageService.update(reqOf(List.of(1L, 2L)), PACKAGE_ID);

        verify(tenantService, never()).updateTenantMenu(any(), any());
        verify(tenantService).invalidateSessionsByPackageId(PACKAGE_ID);
    }

    @Test
    void shouldRejectDeleteWhenTenantsBoundToPackage() {
        when(tenantService.countByPackageIds(List.of(PACKAGE_ID))).thenReturn(2L);
        List<Long> ids = List.of(PACKAGE_ID);

        BusinessException exception = assertThrows(BusinessException.class, () -> packageService
            .beforeDelete(ids));

        assertEquals("所选套餐存在关联租户，不允许删除", exception.getMessage());
    }

    @Test
    void shouldAllowDeleteWhenNoTenantBound() {
        when(tenantService.countByPackageIds(List.of(PACKAGE_ID))).thenReturn(0L);

        packageService.beforeDelete(List.of(PACKAGE_ID));

        verify(tenantService).countByPackageIds(List.of(PACKAGE_ID));
    }

    @Test
    void shouldRejectDisabledPackageOnCheckStatus() {
        PackageDO entity = new PackageDO();
        entity.setStatus(DisEnableStatusEnum.DISABLE);
        doReturn(entity).when(packageService).getById(PACKAGE_ID);

        BusinessException exception = assertThrows(BusinessException.class, () -> packageService
            .checkStatus(PACKAGE_ID));

        assertEquals("租户套餐已被禁用", exception.getMessage());
    }

    @Test
    void shouldPassCheckStatusForEnabledPackage() {
        PackageDO entity = new PackageDO();
        entity.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(entity).when(packageService).getById(PACKAGE_ID);

        packageService.checkStatus(PACKAGE_ID);
    }

    private void stubInsertPackage(Long id) {
        doAnswer(invocation -> {
            PackageDO entity = invocation.getArgument(0);
            entity.setId(id);
            return 1;
        }).when(packageMapper).insert(any(PackageDO.class));
    }

    private PackageReq reqOf(List<Long> menuIds) {
        PackageReq req = new PackageReq();
        req.setName("测试套餐");
        req.setMenuIds(menuIds);
        return req;
    }

    private void stubExistsQuery(boolean exists) {
        @SuppressWarnings("unchecked")
        LambdaQueryChainWrapper<PackageDO> queryChain = mock(LambdaQueryChainWrapper.class);
        doReturn(queryChain).when(packageMapper).lambdaQuery();
        doReturn(queryChain).when(queryChain).eq(any(SFunction.class), any());
        lenient().doReturn(queryChain).when(queryChain)
            .ne(anyBoolean(), any(SFunction.class), any());
        when(queryChain.exists()).thenReturn(exists);
    }
}

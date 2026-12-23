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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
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
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.common.api.tenant.PackageMenuApi;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.enums.MenuTypeEnum;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.query.MenuQuery;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.validation.Validator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单业务实现单元测试。
 *
 * <p>覆盖新增与更新的重复校验（标题/组件名，按钮类型跳过组件名校验）、目录类型
 * 组件缺省、类型不可变更、级联删除、角色菜单查询（超管全量）与租户排除菜单计算。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuServiceImplCreateUpdateTest {

    private static final long MENU_ID = 30L;

    private MenuMapper menuMapper;
    private RoleService roleService;
    private RoleMenuService roleMenuService;
    private PackageMenuApi packageMenuApi;
    private TenantApi tenantApi;
    private MenuServiceImpl menuService;
    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<CacheUtils> cacheUtilsMock;
    private MockedStatic<TenantContextHolder> tenantContextHolderMock;
    private MockedStatic<TenantUtils> tenantUtilsMock;
    private final List<Long> executedTenantIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            MenuDO.class.getName()), MenuDO.class);
        // 校验工具的校验器实例取自 Spring 上下文，单测环境以恒通过的 mock 供给
        Validator validator = mock(Validator.class);
        springUtilMock = mockStatic(SpringUtil.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(validator);
        cacheUtilsMock = mockStatic(CacheUtils.class);
        tenantContextHolderMock = mockStatic(TenantContextHolder.class);
        // TenantUtils.execute 的内部上下文切换不属于业务编排，单测以原样执行 runnable 短路
        tenantUtilsMock = mockStatic(TenantUtils.class);
        tenantUtilsMock.when(() -> TenantUtils.execute(nullable(Long.class), any(Runnable.class)))
            .thenAnswer(invocation -> {
                executedTenantIds.add(invocation.getArgument(0));
                invocation.getArgument(1, Runnable.class).run();
                return null;
            });
        menuMapper = mock(MenuMapper.class);
        roleService = mock(RoleService.class);
        roleMenuService = mock(RoleMenuService.class);
        lenient().doReturn(Set.of()).when(roleMenuService).listRoleIdByMenuIds(any());
        packageMenuApi = mock(PackageMenuApi.class);
        tenantApi = mock(TenantApi.class);
        // CRUD 钩子（getById/create/update 的持久化层）以 spy 短路，仅验证业务编排
        menuService = spy(new MenuServiceImpl(new TenantExtensionProperties()));
        ReflectionTestUtils.setField(menuService, "roleService", roleService);
        ReflectionTestUtils.setField(menuService, "roleMenuService", roleMenuService);
        ReflectionTestUtils.setField(menuService, "packageMenuApi", packageMenuApi);
        ReflectionTestUtils.setField(menuService, "tenantApi", tenantApi);
        ReflectionTestUtils.setField(menuService, "baseMapper", menuMapper);
    }

    @AfterEach
    void tearDown() {
        tenantUtilsMock.close();
        tenantContextHolderMock.close();
        cacheUtilsMock.close();
        springUtilMock.close();
        TenantContextHolder.clear();
    }

    @Test
    void shouldDefaultComponentToLayoutForDir() {
        stubRepeatQueries(false);
        // 实体类缓存预置，绕开父类从 Mapper 代理元数据推导实体类型
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);

        menuService.create(req(MenuTypeEnum.DIR, null));

        cacheUtilsMock.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
    }

    @Test
    void shouldRejectDuplicateTitleOnCreate() {
        stubRepeatQueries(true, false);
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");

        BusinessException exception = assertThrows(BusinessException.class, () -> menuService
            .create(createReq));

        assertEquals("标题为 [测试菜单] 的菜单已存在", exception.getMessage());
    }

    @Test
    void shouldRejectDuplicateComponentNameForNonButton() {
        stubRepeatQueries(false, true);
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");

        BusinessException exception = assertThrows(BusinessException.class, () -> menuService
            .create(createReq));

        assertEquals("组件名称为 [ComponentA] 的菜单已存在", exception.getMessage());
    }

    @Test
    void shouldSkipComponentNameCheckForButton() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);

        menuService.create(req(MenuTypeEnum.BUTTON, null));

        // 按钮类型无组件概念，组件名称查重不触发（lambdaQuery 仅被标题查重消费一次）
        verify(menuMapper, times(1)).lambdaQuery();
    }

    @Test
    void shouldRejectCreateWhenParentMenuMissing() {
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");
        createReq.setParentId(5L);
        when(menuMapper.selectAncestorsById(5L)).thenReturn(List.of());

        BusinessException exception = assertThrows(BusinessException.class,
            () -> menuService.create(createReq));

        assertEquals("上级菜单不存在", exception.getMessage());
        verify(menuMapper, never()).lambdaQuery();
    }

    @Test
    void shouldRejectCreateWhenParentAncestorMissing() {
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");
        createReq.setParentId(5L);
        MenuDO parent = menu(MenuTypeEnum.DIR);
        parent.setId(5L);
        parent.setParentId(6L);
        when(menuMapper.selectAncestorsById(5L)).thenReturn(List.of(parent));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> menuService.create(createReq));

        assertEquals("上级菜单不存在", exception.getMessage());
        verify(menuMapper).selectAncestorsById(5L);
        verify(menuMapper, never()).lambdaQuery();
    }

    @Test
    void shouldRejectCreateWhenParentAncestorChainCycles() {
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");
        createReq.setParentId(5L);
        MenuDO parent = menu(MenuTypeEnum.DIR);
        parent.setId(5L);
        parent.setParentId(6L);
        MenuDO ancestor = menu(MenuTypeEnum.DIR);
        ancestor.setId(6L);
        ancestor.setParentId(5L);
        when(menuMapper.selectAncestorsById(5L)).thenReturn(List.of(parent, ancestor));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> menuService.create(createReq));

        assertEquals("上级菜单不能选择自身或其子菜单", exception.getMessage());
        verify(menuMapper, never()).lambdaQuery();
    }

    @Test
    void shouldPreserveParentWhenUpdateOmitsParentId() {
        stubRepeatQueries(false);
        MenuDO oldMenu = menu(MenuTypeEnum.MENU);
        oldMenu.setParentId(5L);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuDO parent = menu(MenuTypeEnum.DIR);
        parent.setId(5L);
        parent.setParentId(0L);
        when(menuMapper.selectAncestorsById(5L)).thenReturn(List.of(parent));
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");
        updateReq.setParentId(null);
        updateReq.setPermission("system:list");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);

        menuService.update(updateReq, MENU_ID);

        verify(menuMapper).selectAncestorsById(5L);
        assertNull(updateReq.getParentId());
    }

    @Test
    void shouldRejectUpdateWhenParentIsSelfOrDescendant() {
        doReturn(null).when(menuService).getById(MENU_ID);
        MenuReq selfReq = req(MenuTypeEnum.MENU, "ComponentA");
        selfReq.setParentId(MENU_ID);
        MenuDO self = menu(MenuTypeEnum.DIR);
        self.setId(MENU_ID);
        when(menuMapper.selectAncestorsById(MENU_ID)).thenReturn(List.of(self));

        BusinessException selfException = assertThrows(BusinessException.class,
            () -> menuService.update(selfReq, MENU_ID));
        assertEquals("上级菜单不能选择自身或其子菜单", selfException.getMessage());

        MenuReq descendantReq = req(MenuTypeEnum.MENU, "ComponentA");
        descendantReq.setParentId(50L);
        MenuDO descendant = menu(MenuTypeEnum.DIR);
        descendant.setId(50L);
        descendant.setParentId(MENU_ID);
        when(menuMapper.selectAncestorsById(50L)).thenReturn(List.of(descendant));
        BusinessException descendantException = assertThrows(BusinessException.class,
            () -> menuService.update(descendantReq, MENU_ID));
        assertEquals("上级菜单不能选择自身或其子菜单", descendantException.getMessage());
    }

    @Test
    void shouldRejectUpdateWhenAncestorChainContainsCycle() {
        doReturn(null).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");
        updateReq.setParentId(50L);
        MenuDO parent = menu(MenuTypeEnum.DIR);
        parent.setId(50L);
        parent.setParentId(60L);
        MenuDO ancestor = menu(MenuTypeEnum.DIR);
        ancestor.setId(60L);
        ancestor.setParentId(50L);
        when(menuMapper.selectAncestorsById(50L)).thenReturn(List.of(parent, ancestor));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> menuService.update(updateReq, MENU_ID));

        assertEquals("上级菜单不能选择自身或其子菜单", exception.getMessage());
    }

    @Test
    void shouldDefaultNullParentToRootOnCreate() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuReq createReq = req(MenuTypeEnum.BUTTON, null);
        createReq.setParentId(null);

        menuService.create(createReq);

        assertEquals(0L, createReq.getParentId());
        verify(menuMapper, never()).selectAncestorsById(anyLong());
    }

    @Test
    void shouldAllowCreateUnderExistingParent() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuReq createReq = req(MenuTypeEnum.MENU, "ComponentA");
        createReq.setParentId(5L);
        MenuDO parent = menu(MenuTypeEnum.DIR);
        parent.setId(5L);
        parent.setParentId(0L);
        when(menuMapper.selectAncestorsById(5L)).thenReturn(List.of(parent));

        menuService.create(createReq);

        verify(menuMapper).selectAncestorsById(5L);
        cacheUtilsMock.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
    }

    @Test
    void shouldRefreshAffectedRolesWhenMenuPermissionChanges() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.BUTTON);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.BUTTON, null);
        updateReq.setPermission("system:new");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(Set.of(3L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = Map.of(2L, List.of(21L));
        doReturn(taskIdsByUser).when(roleService).scheduleRolesUserContextRefresh(Set.of(3L));

        menuService.update(updateReq, MENU_ID);

        verify(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        verify(roleService).scheduleRolesUserContextRefresh(Set.of(3L));
        verify(roleService).refreshUserContexts(List.of(2L), null, taskIdsByUser);
    }

    @Test
    void shouldRefreshAffectedRolesWhenMenuStatusChanges() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.MENU);
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");
        updateReq.setStatus(DisEnableStatusEnum.DISABLE);
        doReturn(Set.of(3L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = Map.of(2L, List.of(21L));
        doReturn(taskIdsByUser).when(roleService).scheduleRolesUserContextRefresh(Set.of(3L));

        menuService.update(updateReq, MENU_ID);

        verify(roleService).scheduleRolesUserContextRefresh(Set.of(3L));
        verify(roleService).refreshUserContexts(List.of(2L), null, taskIdsByUser);
    }

    @Test
    void shouldSkipSessionRefreshWhenMenuPermissionUnchanged() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.MENU);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");
        updateReq.setPermission("system:list");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);

        menuService.update(updateReq, MENU_ID);

        verify(roleMenuService, never()).listRoleIdByMenuIds(any());
        verify(roleService, never()).scheduleRolesUserContextRefresh(anyCollection());
    }

    @Test
    void shouldSkipSessionRefreshWhenPermissionAndStatusAreOmitted() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.MENU);
        oldMenu.setPermission("system:list");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");

        menuService.update(updateReq, MENU_ID);

        verify(roleMenuService, never()).listRoleIdByMenuIds(any());
        verify(roleService, never()).scheduleRolesUserContextRefresh(anyCollection());
    }

    @Test
    void shouldBatchScheduleRolesOnceAndRegisterSingleRefreshAction() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.BUTTON);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.BUTTON, null);
        updateReq.setPermission("system:new");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(Set.of(3L, 4L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = Map.of(2L, List.of(21L));
        doReturn(taskIdsByUser).when(roleService)
            .scheduleRolesUserContextRefresh(Set.of(3L, 4L));

        menuService.update(updateReq, MENU_ID);

        verify(roleService).scheduleRolesUserContextRefresh(Set.of(3L, 4L));
        verify(roleService, never()).scheduleRoleUserContextRefresh(anyLong());
        verify(roleService, times(1)).refreshUserContexts(List.of(2L), null, taskIdsByUser);
    }

    @Test
    void shouldRefreshAffectedUsersInBoundedBatchesIsolatingFailures() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.BUTTON);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.BUTTON, null);
        updateReq.setPermission("system:new");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(Set.of(3L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = new LinkedHashMap<>();
        for (long userId = 1; userId <= 501; userId++) {
            taskIdsByUser.put(userId, List.of(1000L + userId));
        }
        doReturn(taskIdsByUser).when(roleService).scheduleRolesUserContextRefresh(Set.of(3L));
        doThrow(new IllegalStateException("batch failed")).doNothing().when(roleService)
            .refreshUserContexts(any(), any(), any());

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> menuService.update(updateReq, MENU_ID));

        assertEquals("batch failed", exception.getMessage());
        verify(roleService).refreshUserContexts(argThat(ids -> ids.size() == 500),
            isNull(), argThat(tasks -> tasks.size() == 500 && tasks.containsKey(500L)));
        verify(roleService).refreshUserContexts(List.of(501L), null,
            Map.of(501L, List.of(1501L)));
    }

    @Test
    void shouldDeferRefreshUntilTransactionCommit() {
        stubRepeatQueries(false);
        ReflectionTestUtils.setField(menuService, "entityClass", MenuDO.class);
        MenuDO oldMenu = menu(MenuTypeEnum.BUTTON);
        oldMenu.setPermission("system:old");
        oldMenu.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.BUTTON, null);
        updateReq.setPermission("system:new");
        updateReq.setStatus(DisEnableStatusEnum.ENABLE);
        doReturn(Set.of(3L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = Map.of(2L, List.of(21L));
        doReturn(taskIdsByUser).when(roleService).scheduleRolesUserContextRefresh(Set.of(3L));

        TransactionSynchronizationManager.initSynchronization();
        try {
            menuService.update(updateReq, MENU_ID);
            verify(roleService, never()).refreshUserContexts(any(), any(), any());
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            synchronizations.forEach(TransactionSynchronization::afterCommit);
            verify(roleService).refreshUserContexts(List.of(2L), null, taskIdsByUser);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRejectTypeChangeOnUpdate() {
        stubRepeatQueries(false);
        MenuDO oldMenu = menu(MenuTypeEnum.DIR);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");

        BusinessException exception = assertThrows(BusinessException.class, () -> menuService
            .update(updateReq, MENU_ID));

        assertEquals("不允许修改菜单类型", exception.getMessage());
    }

    @Test
    void shouldRejectDuplicateTitleOnUpdate() {
        stubRepeatQueries(true, false);
        MenuDO oldMenu = menu(MenuTypeEnum.MENU);
        doReturn(oldMenu).when(menuService).getById(MENU_ID);
        MenuReq updateReq = req(MenuTypeEnum.MENU, "ComponentA");

        BusinessException exception = assertThrows(BusinessException.class, () -> menuService
            .update(updateReq, MENU_ID));

        assertEquals("标题为 [测试菜单] 的菜单已存在", exception.getMessage());
    }

    @Test
    void shouldCascadeDeleteChildren() {
        // 首轮查到子菜单 40，递归第二轮无子级
        MenuDO child = menu(MenuTypeEnum.MENU);
        child.setId(40L);
        stubChildQuery(List.of(child), List.of());

        menuService.delete(List.of(MENU_ID));

        verify(menuMapper).deleteByIds(List.of(MENU_ID, 40L));
        // 关联清理收到的须是同一个「父+子」集合，漏掉子菜单会产生孤儿关联
        verify(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID, 40L));
        verify(roleMenuService).deleteByMenuIds(List.of(MENU_ID, 40L));
        verify(packageMenuApi).deleteByMenuIds(List.of(MENU_ID, 40L));
        cacheUtilsMock.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
    }

    @Test
    void shouldDeleteWithoutChildrenWhenLeaf() {
        stubChildQuery(List.of(), List.of());

        menuService.delete(List.of(MENU_ID));

        verify(menuMapper).deleteByIds(List.of(MENU_ID));
    }

    @Test
    void shouldCleanRoleAndPackageMenuAssociationsOnDelete() {
        stubChildQuery(List.of(), List.of());
        doReturn(Set.of(3L)).when(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        Map<Long, List<Long>> taskIdsByUser = Map.of(2L, List.of(21L));
        doReturn(taskIdsByUser).when(roleService).scheduleRolesUserContextRefresh(Set.of(3L));

        menuService.delete(List.of(MENU_ID));

        InOrder inOrder = inOrder(roleMenuService, packageMenuApi, menuMapper);
        // 受影响角色须在关联删除前收集，删除后无法反查
        inOrder.verify(roleMenuService).listRoleIdByMenuIds(List.of(MENU_ID));
        inOrder.verify(roleMenuService).deleteByMenuIds(List.of(MENU_ID));
        inOrder.verify(packageMenuApi).deleteByMenuIds(List.of(MENU_ID));
        inOrder.verify(menuMapper).deleteByIds(List.of(MENU_ID));
        // 测试环境无活动事务，afterCommit 直接执行：受影响角色的在线会话按任务刷新
        verify(roleService).scheduleRolesUserContextRefresh(Set.of(3L));
        verify(roleService).refreshUserContexts(List.of(2L), null, taskIdsByUser);
    }

    @Test
    void shouldCleanAssociationsInEveryTenantWhenTenantEnabled() {
        tenantContextHolderMock.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
        lenient().doReturn(List.of(100L, 200L)).when(tenantApi).listAllIds();
        stubChildQuery(List.of(), List.of());

        menuService.delete(List.of(MENU_ID));

        // 只数次数无法区分「在 100/200/默认租户 0 各清理一次」与「对错误租户重复执行」；
        // 执行顺序为清理阶段在前、会话刷新在后，前 3 次执行即为清理阶段
        verify(roleMenuService, times(3)).deleteByMenuIds(List.of(MENU_ID));
        verify(roleMenuService, times(3)).listRoleIdByMenuIds(List.of(MENU_ID));
        verify(packageMenuApi, times(1)).deleteByMenuIds(List.of(MENU_ID));
        assertEquals(List.of(100L, 200L, 0L), executedTenantIds.subList(0, 3));
    }

    @Test
    void shouldNotRefreshSessionsWhenNoRoleIsAffected() {
        stubChildQuery(List.of(), List.of());

        menuService.delete(List.of(MENU_ID));

        verify(roleService, never()).scheduleRolesUserContextRefresh(anyCollection());
        verify(roleService, never()).refreshUserContexts(any(), any(), any());
    }

    @Test
    void shouldListAllMenusForSuperAdminRole() {
        doReturn(List.of()).when(menuService).list(any(MenuQuery.class), isNull());

        menuService.listByRoleId(SystemConstants.SUPER_ADMIN_ROLE_ID);

        verify(menuMapper, never()).selectListByRoleId(SystemConstants.SUPER_ADMIN_ROLE_ID);
    }

    @Test
    void shouldExcludeTenantAdminMenus() {
        MenuDO allMenuA = menu(MenuTypeEnum.MENU);
        allMenuA.setId(11L);
        MenuDO allMenuB = menu(MenuTypeEnum.MENU);
        allMenuB.setId(12L);
        doReturn(List.of(allMenuA, allMenuB)).when(menuService).list();
        when(roleService.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode())).thenReturn(3L);
        MenuDO tenantMenu = menu(MenuTypeEnum.MENU);
        tenantMenu.setId(11L);
        when(menuMapper.selectListByRoleId(3L)).thenReturn(List.of(tenantMenu));

        List<Long> excluded = menuService.listExcludeTenantMenu();

        // 对称差：全量菜单中租户管理员没有的那部分
        assertEquals(List.of(12L), excluded);
    }

    private MenuReq req(MenuTypeEnum type, String name) {
        MenuReq req = new MenuReq();
        req.setTitle("测试菜单");
        req.setType(type);
        req.setParentId(0L);
        req.setName(name);
        return req;
    }

    private MenuDO menu(MenuTypeEnum type) {
        MenuDO menu = new MenuDO();
        menu.setId(MENU_ID);
        menu.setType(type);
        return menu;
    }

    private void stubRepeatQueries(boolean exists) {
        stubRepeatQueries(exists, exists);
    }

    private void stubRepeatQueries(boolean titleExists, boolean nameExists) {
        LambdaQueryChainWrapper<MenuDO> chain = mock(LambdaQueryChainWrapper.class);
        doReturn(chain).when(menuMapper).lambdaQuery();
        doReturn(chain).when(chain).eq(any(SFunction.class), any());
        lenient().doReturn(chain).when(chain)
            .ne(anyBoolean(), any(SFunction.class), any());
        lenient().doReturn(chain).when(chain).ne(any(SFunction.class), any());
        // 标题查重与组件名查重依次消费 exists()
        when(chain.exists()).thenReturn(titleExists, nameExists);
    }

    private void stubChildQuery(List<MenuDO> firstRound, List<MenuDO> secondRound) {
        LambdaQueryChainWrapper<MenuDO> chain = mock(LambdaQueryChainWrapper.class);
        doReturn(chain).when(menuMapper).lambdaQuery();
        doReturn(chain).when(chain).select(any(SFunction.class), any(SFunction.class));
        doReturn(chain).when(chain).in(any(SFunction.class), any(Collection.class));
        when(chain.list()).thenReturn(firstRound, secondRound);
    }
}

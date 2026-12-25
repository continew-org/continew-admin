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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;
import top.continew.starter.cache.multicache.util.CacheUtils;

import jakarta.validation.Validator;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 角色功能权限变更时会话快照同步时机的测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class RoleServiceImplUpdatePermissionTimingTest {

    private static final long ROLE_ID = 9L;
    private static final long TARGET_USER_ID = 2L;

    private UserRoleService userRoleService;
    private RoleMenuService roleMenuService;
    private RoleMapper roleMapper;
    private UserMapper userMapper;
    private MenuService menuService;
    private RoleServiceImpl roleService;
    private RefreshTokenService refreshTokenService;
    private SessionRefreshTaskManager sessionRefreshTaskManager;
    private UserContext targetContext;
    private SaSession targetSession;
    private RolePermissionUpdateReq req;
    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<CacheUtils> cacheUtilsMock;

    @BeforeEach
    void setUp() {
        // 校验工具的校验器实例取自 Spring 上下文，单测环境以 mock 供给
        springUtilMock = mockStatic(SpringUtil.class);
        cacheUtilsMock = mockStatic(CacheUtils.class);
        Validator validator = mock(Validator.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(validator);
        userRoleService = mock(UserRoleService.class);
        roleMenuService = mock(RoleMenuService.class);
        menuService = mock(MenuService.class);
        // 平台侧无套餐上限；提交菜单均视为存在，聚焦会话快照写入时机
        when(menuService.listCurrentTenantMenuIds()).thenReturn(null);
        when(menuService.listByIds(any())).thenReturn(List.of(menu(1L), menu(2L)));
        when(menuService.listPermissionsByUserIds(anyCollection()))
            .thenReturn(Map.of(TARGET_USER_ID, Set.of("system:user:list")));
        roleService = spy(new RoleServiceImpl(roleMenuService, mock(RoleDeptService.class),
            mock(RoleDataRuleMapper.class), mock(RoleDataFieldMapper.class)));
        refreshTokenService = mock(RefreshTokenService.class);
        sessionRefreshTaskManager = mock(SessionRefreshTaskManager.class);
        ReflectionTestUtils.setField(roleService, "userContextLock",
            new UserContextLock(mock(RefreshSessionStore.class)));
        ReflectionTestUtils.setField(roleService, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(roleService, "sessionRefreshTaskManager",
            sessionRefreshTaskManager);
        ReflectionTestUtils.setField(roleService, "menuService", menuService);
        ReflectionTestUtils.setField(roleService, "userRoleService", userRoleService);
        roleMapper = mock(RoleMapper.class);
        userMapper = mock(UserMapper.class);
        ReflectionTestUtils.setField(roleService, "userMapper", userMapper);
        ReflectionTestUtils.setField(roleService, "baseMapper", roleMapper);
        // 父类 getById 经实体类缓存推导实体类型，mock Mapper 缺少代理元数据，预置绕开
        ReflectionTestUtils.setField(roleService, "entityClass", RoleDO.class);
        when(userRoleService.listRoleIdsByUserIds(anyCollection())).thenReturn(Map.of());
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), any()))
            .thenAnswer(invocation -> List.copyOf((Collection<Long>) invocation.getArgument(0)));
        when(sessionRefreshTaskManager.schedule(anyCollection(), any()))
            .thenReturn(Map.of(TARGET_USER_ID, List.of(101L)));
        SessionRefreshTaskDO refreshTask = new SessionRefreshTaskDO();
        refreshTask.setId(101L);
        refreshTask.setUserId(TARGET_USER_ID);
        when(sessionRefreshTaskManager.claim(List.of(101L))).thenReturn(
            new SessionRefreshTaskManager.ClaimLease("claim-token", List.of(refreshTask)));
        RoleDO role = new RoleDO();
        role.setId(ROLE_ID);
        role.setName("测试角色");
        role.setIsSystem(false);
        // super.getById 为显式父类调用，无法经代理拦截，由 baseMapper 兜住
        when(roleMapper.selectById(ROLE_ID)).thenReturn(role);
        LambdaUpdateChainWrapper<RoleDO> updateChain = mockChain();
        when(roleMapper.lambdaUpdate()).thenReturn(updateChain);
        req = new RolePermissionUpdateReq();
        req.setMenuIds(List.of(1L, 2L));
        req.setMenuCheckStrictly(Boolean.TRUE);
        targetContext = context(TARGET_USER_ID);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        UserContextHolder.clearContext();
        cacheUtilsMock.close();
        springUtilMock.close();
    }

    @SuppressWarnings("unchecked")
    private static LambdaUpdateChainWrapper<RoleDO> mockChain() {
        LambdaUpdateChainWrapper<RoleDO> chain = mock(LambdaUpdateChainWrapper.class);
        when(chain.set(any(SFunction.class), any())).thenReturn(chain);
        when(chain.eq(any(SFunction.class), any())).thenReturn(chain);
        when(chain.update()).thenReturn(true);
        return chain;
    }

    private MockedStatic<StpUtil> stubOnlineTargetUser() {
        MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
        targetSession = mock(SaSession.class);
        when(targetSession.getModel(SaSession.USER, UserContext.class)).thenReturn(targetContext);
        stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
            .thenReturn(targetSession);
        when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));
        return stpUtil;
    }

    @Test
    void shouldNotWriteSessionSnapshotBeforeCommit() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            roleService.updatePermission(ROLE_ID, req);

            // 事务未提交时不写会话快照，也不提前失效角色菜单缓存；回滚则不执行提交后动作
            verify(sessionRefreshTaskManager).schedule(List.of(TARGET_USER_ID), null);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
            stpUtil.verify(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false), never());
            cacheUtilsMock.verifyNoInteractions();
        }
    }

    @Test
    void shouldWriteSessionSnapshotAfterCommit() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            roleService.updatePermission(ROLE_ID, req);

            triggerAfterCommitCallbacks();

            // 提交后写入快照并按角色失效菜单缓存，在线用户的角色与权限随会话刷新
            verify(targetSession).set(SaSession.USER, targetContext);
            cacheUtilsMock
                .verify(() -> CacheUtils.evict(CacheConstants.ROLE_MENU_KEY_PREFIX, ROLE_ID));
            assertEquals(Set.of(), targetContext.getRoles());
            assertEquals(Set.of(), targetContext.getPermissions());
            verify(sessionRefreshTaskManager).complete(List.of(101L), "claim-token");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRefreshSessionWhenCacheEvictFailsAfterCommit() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(true);
        IllegalStateException cacheFailure = new IllegalStateException("cache unavailable");
        cacheUtilsMock.when(
            () -> CacheUtils.evict(CacheConstants.ROLE_MENU_KEY_PREFIX, ROLE_ID))
            .thenThrow(cacheFailure);
        when(userRoleService.listRoleIdsByUserIds(List.of(TARGET_USER_ID)))
            .thenReturn(Map.of(TARGET_USER_ID, List.of(ROLE_ID)));
        RoleDO role = new RoleDO();
        role.setId(ROLE_ID);
        role.setCode("test");
        LambdaQueryChainWrapper<RoleDO> queryChain = mock(LambdaQueryChainWrapper.class);
        when(roleMapper.lambdaQuery()).thenReturn(queryChain);
        when(queryChain.select(any(SFunction.class), any(SFunction.class), any(SFunction.class)))
            .thenReturn(queryChain);
        when(queryChain.in(any(SFunction.class), anyCollection())).thenReturn(queryChain);
        when(queryChain.list()).thenReturn(List.of(role));
        targetContext.setRoles(Set.of());
        targetContext.setPermissions(Set.of("old:permission"));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            roleService.updatePermission(ROLE_ID, req);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                RoleServiceImplUpdatePermissionTimingTest::triggerAfterCommitCallbacks);
            assertSame(cacheFailure, thrown);

            // 缓存失效异常不能跳过在线会话刷新，否则旧令牌继续携带已撤销权限
            verify(targetSession).set(SaSession.USER, targetContext);
            assertEquals(Set.of(ROLE_ID), targetContext.getRoles().stream().map(r -> r.getId())
                .collect(Collectors.toSet()));
            assertEquals(Set.of("system:user:list"), targetContext.getPermissions());
            verify(sessionRefreshTaskManager).complete(List.of(101L), "claim-token");
        }
    }

    @Test
    void shouldKeepCacheFailureWhenSessionRefreshAlsoFails() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(true);
        IllegalStateException cacheFailure = new IllegalStateException("cache unavailable");
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        cacheUtilsMock.when(
            () -> CacheUtils.evict(CacheConstants.ROLE_MENU_KEY_PREFIX, ROLE_ID))
            .thenThrow(cacheFailure);
        when(sessionRefreshTaskManager.markCompensationRequired(anyCollection(), anyString()))
            .thenReturn(true);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            when(targetSession.getModel(SaSession.USER, UserContext.class))
                .thenThrow(refreshFailure);
            roleService.updatePermission(ROLE_ID, req);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                RoleServiceImplUpdatePermissionTimingTest::triggerAfterCommitCallbacks);
            assertSame(cacheFailure, thrown);
            assertSame(refreshFailure, thrown.getSuppressed()[0]);
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID));
            verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager).complete(List.of(101L), "claim-token");
        }
    }

    @Test
    void shouldNotRegisterSyncWhenTargetSnapshotFailsInsideTransaction() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(true);
        when(userRoleService.listUserIdByRoleId(ROLE_ID))
            .thenThrow(new IllegalStateException("snapshot failed"));
        TransactionSynchronizationManager.initSynchronization();

        assertThrows(IllegalStateException.class,
            () -> roleService.updatePermission(ROLE_ID, req));

        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
    }

    @Test
    void shouldNotRegisterSyncWhenMenusUnchanged() {
        when(roleMenuService.add(req.getMenuIds(), ROLE_ID)).thenReturn(false);
        TransactionSynchronizationManager.initSynchronization();

        roleService.updatePermission(ROLE_ID, req);

        // 功能权限无变更时不注册同步，事务同步表保持为空，也不失效缓存
        assertTrue(TransactionSynchronizationManager.getSynchronizations().isEmpty());
        cacheUtilsMock.verifyNoInteractions();
        verify(sessionRefreshTaskManager, never()).schedule(anyCollection(), any());
    }

    private static void triggerAfterCommitCallbacks() {
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit);
    }

    private static UserContext context(Long id) {
        UserContext context = new UserContext();
        context.setId(id);
        return context;
    }

    private static MenuDO menu(Long id) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        return menu;
    }
}

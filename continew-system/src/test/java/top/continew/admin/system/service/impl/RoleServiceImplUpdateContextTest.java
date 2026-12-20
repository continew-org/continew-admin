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

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 角色权限变更后同步在线用户上下文的测试。
 *
 * <p>{@code updateUserContext} 遍历的是目标用户的上下文，用
 * {@code UserContextHolder.setContext} 写入会把他人上下文留在当前请求线程上，同一请求后续步骤
 * 把它当作自己的上下文读取（跨用户串用）。同步他人会话数据不应触碰线程本地。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class RoleServiceImplUpdateContextTest {

    private static final long ROLE_ID = 9L;
    private static final long CURRENT_USER_ID = 1L;
    private static final long TARGET_USER_ID = 2L;

    private UserRoleService userRoleService;
    private RoleMapper roleMapper;
    private MenuService menuService;
    private RefreshTokenService refreshTokenService;
    private RoleServiceImpl roleService;
    private UserContext currentContext;
    private RefreshSessionStore refreshSessionStore;
    private MockedStatic<TenantContextHolder> tenantContextHolderMock;

    @BeforeEach
    void setUp() {
        userRoleService = mock(UserRoleService.class);
        refreshSessionStore = mock(RefreshSessionStore.class);
        roleService =
            spy(new RoleServiceImpl(mock(RoleMenuService.class), mock(RoleDeptService.class),
                mock(RoleDataRuleMapper.class), mock(RoleDataFieldMapper.class)));
        roleMapper = mock(RoleMapper.class);
        menuService = mock(MenuService.class);
        refreshTokenService = mock(RefreshTokenService.class);
        ReflectionTestUtils.setField(roleService, "userContextLock",
            new UserContextLock(refreshSessionStore));
        ReflectionTestUtils.setField(roleService, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(roleService, "menuService", menuService);
        ReflectionTestUtils.setField(roleService, "userRoleService", userRoleService);
        ReflectionTestUtils.setField(roleService, "baseMapper", roleMapper);
        ReflectionTestUtils.setField(roleService, "entityClass", RoleDO.class);
        tenantContextHolderMock = mockStatic(TenantContextHolder.class);
        tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(null);
        currentContext = context(CURRENT_USER_ID);
        UserContextHolder.setContext(currentContext, false);
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clearContext();
        tenantContextHolderMock.close();
    }

    private static UserContext context(Long id) {
        UserContext context = new UserContext();
        context.setId(id);
        return context;
    }

    @Test
    void shouldSyncTargetUserSessionWithoutPollutingCurrentThread() {
        UserContext targetContext = context(TARGET_USER_ID);
        SaSession targetSession = sessionOf(targetContext);
        SaSession currentSession = sessionOf(currentContext);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID))
                .thenReturn(targetSession);
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(CURRENT_USER_ID);
            stpUtil.when(StpUtil::getSession).thenReturn(currentSession);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));

            roleService.updateUserContext(ROLE_ID);

            // 目标用户的会话被同步，权限变更对其在线会话生效
            verify(targetSession).set(SaSession.USER, targetContext);
            // 当前线程未被写入：读到的还是自己的上下文，且没有因归属不符而回源会话
            assertSame(currentContext, UserContextHolder.getContext());
            stpUtil.verify(StpUtil::getSession, never());
        }
    }

    @Test
    void shouldSkipOfflineTargetUser() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false)).thenReturn(null);
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(CURRENT_USER_ID);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));

            roleService.updateUserContext(ROLE_ID);

            // 目标用户不在线（无会话）时不写任何数据，也不影响当前线程
            stpUtil.verify(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID), never());
            assertSame(currentContext, UserContextHolder.getContext());
        }
    }

    @Test
    void shouldSkipTargetUserInAnotherTenant() {
        UserContext targetContext = context(TARGET_USER_ID);
        targetContext.setTenantId(2L);
        SaSession targetSession = sessionOf(targetContext);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(1L);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));

            roleService.updateUserContext(ROLE_ID);

            verify(targetSession, never()).set(any(), any());
        }
    }

    private static SaSession sessionOf(UserContext context) {
        SaSession session = mock(SaSession.class);
        when(session.getModel(SaSession.USER, UserContext.class)).thenReturn(context);
        return session;
    }

    @Test
    void shouldReadLatestSessionSnapshotInsideUserLock() {
        AtomicBoolean locked = new AtomicBoolean(false);
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(TARGET_USER_ID)).thenAnswer(invocation -> {
            locked.set(true);
            return lock;
        });
        doAnswer(invocation -> {
            locked.set(false);
            return null;
        }).when(lock).close();
        UserContext targetContext = context(TARGET_USER_ID);
        SaSession targetSession = mock(SaSession.class);
        when(targetSession.getModel(SaSession.USER, UserContext.class)).thenAnswer(invocation -> {
            assertTrue(locked.get());
            return targetContext;
        });
        when(userRoleService.listRoleIdByUserId(TARGET_USER_ID)).thenAnswer(invocation -> {
            assertTrue(locked.get());
            return List.of();
        });
        doAnswer(invocation -> {
            assertTrue(locked.get());
            return null;
        }).when(targetSession).set(SaSession.USER, targetContext);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(CURRENT_USER_ID);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));

            roleService.updateUserContext(ROLE_ID);

            InOrder inOrder = inOrder(refreshSessionStore, targetSession, userRoleService, lock);
            inOrder.verify(refreshSessionStore).lockUserPolicy(TARGET_USER_ID);
            inOrder.verify(targetSession).getModel(SaSession.USER, UserContext.class);
            inOrder.verify(userRoleService).listRoleIdByUserId(TARGET_USER_ID);
            inOrder.verify(targetSession).set(SaSession.USER, targetContext);
            inOrder.verify(lock).close();
            assertFalse(locked.get());
            verifyNoInteractions(menuService);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldUseRoleCodeAndAvoidMenuPermissionQueryForSuperAdmin() {
        RoleDO role = new RoleDO();
        role.setId(ROLE_ID);
        role.setCode(RoleCodeEnum.SUPER_ADMIN.getCode());
        role.setDataScope(DataScopeEnum.ALL);
        LambdaQueryChainWrapper<RoleDO> chain = mock(LambdaQueryChainWrapper.class);
        when(roleMapper.lambdaQuery()).thenReturn(chain);
        when(chain.select(any(SFunction.class), any(SFunction.class), any(SFunction.class)))
            .thenReturn(chain);
        when(chain.in(any(SFunction.class), anyCollection())).thenReturn(chain);
        when(chain.list()).thenReturn(List.of(role));
        UserContext targetContext = context(TARGET_USER_ID);
        SaSession targetSession = sessionOf(targetContext);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));
            when(userRoleService.listRoleIdByUserId(TARGET_USER_ID)).thenReturn(List.of(ROLE_ID));

            roleService.updateUserContext(ROLE_ID);

            assertThat(targetContext.getRoles()).hasSize(1);
            assertThat(targetContext.getPermissions()).contains(SystemConstants.ALL_PERMISSION);
            verifyNoInteractions(menuService);
        }
    }

    @Test
    void shouldRetryFailedUserRefreshAndContinueRemainingUsers() {
        UserContext context2 = context(2L);
        UserContext context3 = context(3L);
        SaSession session2 = sessionOf(context2);
        SaSession session3 = sessionOf(context3);
        IllegalStateException transientFailure = new IllegalStateException("transient");
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(3L, false)).thenReturn(session3);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(2L, 3L));
            when(userRoleService.listRoleIdByUserId(2L))
                .thenThrow(transientFailure)
                .thenReturn(List.of());
            when(userRoleService.listRoleIdByUserId(3L)).thenReturn(List.of());

            roleService.updateUserContext(ROLE_ID);

            verify(session2).set(SaSession.USER, context2);
            verify(session3).set(SaSession.USER, context3);
            verify(refreshTokenService, never()).revokeByUser(anyLong());
        }
    }

    @Test
    void shouldIsolatePersistentUserFailureAndCompensateSession() {
        UserContext context2 = context(2L);
        UserContext context3 = context(3L);
        SaSession session2 = sessionOf(context2);
        SaSession session3 = sessionOf(context3);
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(3L, false)).thenReturn(session3);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(2L, 3L));
            when(userRoleService.listRoleIdByUserId(2L)).thenThrow(refreshFailure);
            when(userRoleService.listRoleIdByUserId(3L)).thenReturn(List.of());

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> roleService.updateUserContext(ROLE_ID));
            assertSame(refreshFailure, thrown);

            verify(session3).set(SaSession.USER, context3);
            verify(session2, never()).set(any(), any());
            stpUtil.verify(() -> StpUtil.kickout(2L));
            verify(refreshTokenService).revokeByUser(2L);
        }
    }

}

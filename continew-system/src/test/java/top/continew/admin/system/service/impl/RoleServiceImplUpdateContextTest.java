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
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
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
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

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
    private UserMapper userMapper;
    private RoleMapper roleMapper;
    private MenuService menuService;
    private RefreshTokenService refreshTokenService;
    private RoleServiceImpl roleService;
    private UserContext currentContext;
    private RefreshSessionStore refreshSessionStore;
    private SessionRefreshTaskManager sessionRefreshTaskManager;
    private MockedStatic<TenantContextHolder> tenantContextHolderMock;

    @BeforeEach
    void setUp() {
        userRoleService = mock(UserRoleService.class);
        refreshSessionStore = mock(RefreshSessionStore.class);
        roleService =
            spy(new RoleServiceImpl(mock(RoleMenuService.class), mock(RoleDeptService.class),
                mock(RoleDataRuleMapper.class), mock(RoleDataFieldMapper.class)));
        roleMapper = mock(RoleMapper.class);
        userMapper = mock(UserMapper.class);
        menuService = mock(MenuService.class);
        refreshTokenService = mock(RefreshTokenService.class);
        sessionRefreshTaskManager = mock(SessionRefreshTaskManager.class);
        ReflectionTestUtils.setField(roleService, "userContextLock",
            new UserContextLock(refreshSessionStore));
        ReflectionTestUtils.setField(roleService, "refreshTokenService", refreshTokenService);
        ReflectionTestUtils.setField(roleService, "sessionRefreshTaskManager",
            sessionRefreshTaskManager);
        ReflectionTestUtils.setField(roleService, "menuService", menuService);
        ReflectionTestUtils.setField(roleService, "userRoleService", userRoleService);
        ReflectionTestUtils.setField(roleService, "userMapper", userMapper);
        ReflectionTestUtils.setField(roleService, "baseMapper", roleMapper);
        ReflectionTestUtils.setField(roleService, "entityClass", RoleDO.class);
        tenantContextHolderMock = mockStatic(TenantContextHolder.class);
        tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(null);
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), any()))
            .thenAnswer(invocation -> List.copyOf((Collection<Long>) invocation.getArgument(0)));
        when(userRoleService.listRoleIdsByUserIds(anyCollection())).thenReturn(Map.of());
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
            verify(userMapper).selectIdsByIdsAndTenantId(List.of(TARGET_USER_ID), 0L);
            // 当前线程未被写入：读到的还是自己的上下文，且没有因归属不符而回源会话
            assertSame(currentContext, UserContextHolder.getContext());
            stpUtil.verify(StpUtil::getSession, never());
        }
    }

    @Test
    void shouldRejectMismatchedSessionContextIdAndCompensateTargetUser() {
        UserContext mismatchedContext = context(CURRENT_USER_ID + 100);
        SaSession targetSession = sessionOf(mismatchedContext);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(TARGET_USER_ID));

            assertThrows(IllegalStateException.class, () -> roleService.updateUserContext(ROLE_ID));

            verify(targetSession, never()).set(any(), any());
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID));
            verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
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

            InOrder inOrder = inOrder(refreshSessionStore, targetSession, lock);
            inOrder.verify(refreshSessionStore).lockUserPolicy(TARGET_USER_ID);
            inOrder.verify(targetSession).getModel(SaSession.USER, UserContext.class);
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
            when(userRoleService.listRoleIdsByUserIds(List.of(TARGET_USER_ID)))
                .thenReturn(Map.of(TARGET_USER_ID, List.of(ROLE_ID)));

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
            when(session2.getModel(SaSession.USER, UserContext.class))
                .thenThrow(transientFailure).thenReturn(context2);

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
            when(session2.getModel(SaSession.USER, UserContext.class))
                .thenThrow(refreshFailure);

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> roleService.updateUserContext(ROLE_ID));
            assertSame(refreshFailure, thrown);

            verify(session3).set(SaSession.USER, context3);
            verify(session2, never()).set(any(), any());
            stpUtil.verify(() -> StpUtil.kickout(2L));
            verify(refreshTokenService).revokeByUser(2L);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldFilterUnconfirmedTenantUsersBeforeRefreshAndCompensation() {
        UserContext context2 = context(2L);
        UserContext context3 = context(3L);
        SaSession session2 = sessionOf(context2);
        SaSession session3 = sessionOf(context3);
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), any()))
            .thenReturn(List.of(3L));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(3L, false)).thenReturn(session3);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(2L, 3L));

            roleService.updateUserContext(ROLE_ID);

            verify(session3).set(SaSession.USER, context3);
            verify(session2, never()).set(any(), any());
            stpUtil.verify(() -> StpUtil.kickout(2L), never());
            verify(refreshTokenService, never()).revokeByUser(2L);
        }
    }

    @Test
    void shouldCompensateEachFailedUserEvenWhenKickoutFails() {
        UserContext context2 = context(2L);
        UserContext context3 = context(3L);
        SaSession session2 = sessionOf(context2);
        SaSession session3 = sessionOf(context3);
        IllegalStateException user2First = new IllegalStateException("user2 first");
        IllegalStateException user2Retry = new IllegalStateException("user2 retry");
        IllegalStateException user3First = new IllegalStateException("user3 first");
        IllegalStateException user3Retry = new IllegalStateException("user3 retry");
        IllegalStateException kickoutFailure = new IllegalStateException("kickout failed");
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(3L, false)).thenReturn(session3);
            stpUtil.when(() -> StpUtil.kickout(2L)).thenThrow(kickoutFailure);
            when(session2.getModel(SaSession.USER, UserContext.class))
                .thenThrow(user2First, user2Retry);
            when(session3.getModel(SaSession.USER, UserContext.class))
                .thenThrow(user3First, user3Retry);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(2L, 3L));

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> roleService.updateUserContext(ROLE_ID));

            assertSame(user2First, thrown);
            assertThat(thrown.getSuppressed()).containsExactly(user2Retry, user3First);
            assertThat(user2Retry.getSuppressed()).containsExactly(kickoutFailure);
            assertThat(user3First.getSuppressed()).containsExactly(user3Retry);
            verify(refreshTokenService).revokeByUser(2L);
            stpUtil.verify(() -> StpUtil.kickout(3L));
            verify(refreshTokenService).revokeByUser(3L);
        }
    }

    @Test
    void shouldKeepPendingRefreshTaskWhenCompensationFails() {
        UserContext context2 = context(2L);
        SaSession session2 = sessionOf(context2);
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        IllegalStateException kickoutFailure = new IllegalStateException("kickout failed");
        IllegalStateException revokeFailure = new IllegalStateException("revoke failed");
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.kickout(2L)).thenThrow(kickoutFailure);
            when(session2.getModel(SaSession.USER, UserContext.class))
                .thenThrow(refreshFailure);
            doThrow(revokeFailure).when(refreshTokenService).revokeByUser(2L);
            when(userRoleService.listUserIdByRoleId(ROLE_ID)).thenReturn(List.of(2L));

            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> roleService.updateUserContext(ROLE_ID));

            assertSame(refreshFailure, thrown);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldRetryPendingTaskUnderTenantContextAndCompleteOnRecovery() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        UserContext targetContext = context(TARGET_USER_ID);
        targetContext.setTenantId(3L);
        SaSession targetSession = sessionOf(targetContext);
        IllegalStateException transientFailure = new IllegalStateException("transient");
        when(targetSession.getModel(SaSession.USER, UserContext.class))
            .thenThrow(transientFailure).thenReturn(targetContext);
        UserDO refreshedUser = new UserDO();
        refreshedUser.setId(TARGET_USER_ID);
        refreshedUser.setDeptId(30L);
        when(userMapper.selectDeptByIdAndTenantId(TARGET_USER_ID, 3L))
            .thenReturn(refreshedUser);
        AtomicLong observedTenantId = new AtomicLong();
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    observedTenantId.set(invocation.getArgument(0));
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);

            roleService.retryPendingSessionRefreshTasks();

            assertThat(observedTenantId.get()).isEqualTo(3L);
            verify(targetSession).set(SaSession.USER, targetContext);
            assertThat(targetContext.getDeptId()).isEqualTo(30L);
            verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
            verify(sessionRefreshTaskManager, never())
                .recordFailure(any(SessionRefreshTaskDO.class), anyString(), anyBoolean());
        }
    }

    @Test
    void shouldRecordRetryFailureAndContinueNextPendingTask() {
        SessionRefreshTaskDO first = new SessionRefreshTaskDO();
        first.setId(11L);
        first.setTenantId(3L);
        first.setUserId(2L);
        SessionRefreshTaskDO second = new SessionRefreshTaskDO();
        second.setId(12L);
        second.setTenantId(3L);
        second.setUserId(4L);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", first, second));
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(first), "claim-token"))
            .thenReturn(true);
        UserContext context2 = context(2L);
        context2.setTenantId(3L);
        UserContext context4 = context(4L);
        context4.setTenantId(3L);
        SaSession session2 = sessionOf(context2);
        SaSession session4 = sessionOf(context4);
        IllegalStateException refreshFailure = new IllegalStateException("refresh failed");
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);
            stpUtil.when(() -> StpUtil.getSessionByLoginId(4L, false)).thenReturn(session4);
            when(session2.getModel(SaSession.USER, UserContext.class))
                .thenThrow(refreshFailure);
            doThrow(new IllegalStateException("revoke failed")).when(refreshTokenService)
                .revokeByUser(2L);

            roleService.retryPendingSessionRefreshTasks();

            verify(sessionRefreshTaskManager).recordFailure(first, "claim-token", true);
            verify(session4).set(SaSession.USER, context4);
            verify(sessionRefreshTaskManager).complete(List.of(12L), "claim-token");
        }
    }

    @Test
    void shouldCompensateInvalidateTaskEvenWhenUserMissing() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.INVALIDATE);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(true);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID));
            verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
            verify(sessionRefreshTaskManager, never())
                .recordFailure(any(SessionRefreshTaskDO.class), anyString(), anyBoolean());
        }
    }

    @Test
    void shouldSkipInvalidateWhenTaskLeaseWasStolen() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.INVALIDATE);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(false);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), never());
            verify(refreshTokenService, never()).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldCompleteRefreshTaskForMissingUserWithoutTouchingAnotherTenant() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.REFRESH);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(userMapper.selectIdsByIdsAndTenantId(List.of(TARGET_USER_ID), 3L))
            .thenReturn(List.of());
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), never());
            verify(refreshTokenService, never()).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
        }
    }

    @Test
    void shouldKeepInvalidateTaskPendingWhenRevokeFails() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.INVALIDATE);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(true);
        doThrow(new IllegalStateException("revoke failed")).when(refreshTokenService)
            .revokeByUser(TARGET_USER_ID);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            verify(sessionRefreshTaskManager).recordFailure(task, "claim-token", true);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldStillRevokeWhenInvalidateKickoutFails() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.INVALIDATE);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(true);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            stpUtil.when(() -> StpUtil.kickout(TARGET_USER_ID))
                .thenThrow(new IllegalStateException("kickout failed"));

            roleService.retryPendingSessionRefreshTasks();

            verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager).recordFailure(task, "claim-token", false);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldRefreshImmediatelyWhenTaskLeaseWasLost() {
        UserContext targetContext = context(TARGET_USER_ID);
        SaSession targetSession = sessionOf(targetContext);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(SessionRefreshTaskManager.ClaimLease.empty());
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);

            roleService.refreshUserContexts(List.of(TARGET_USER_ID), 0L,
                Map.of(TARGET_USER_ID, List.of(11L)));

            verify(sessionRefreshTaskManager).claim(List.of(11L));
            verify(targetSession).set(SaSession.USER, targetContext);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    @Test
    void shouldRetryOnlyRevokeUnderUserLockWhenRevokeRequired() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setRevokeRequired(1);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(true);
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(TARGET_USER_ID)).thenReturn(lock);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            InOrder order = inOrder(refreshSessionStore, sessionRefreshTaskManager,
                refreshTokenService, lock);
            order.verify(refreshSessionStore).lockUserPolicy(TARGET_USER_ID);
            order.verify(sessionRefreshTaskManager).isClaimed(11L, "claim-token");
            order.verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
            order.verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
            order.verify(lock).close();
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), never());
        }
    }

    @Test
    void shouldCompleteUnconfirmedTenantTasksWhenTenantCheckDropsUser() {
        SessionRefreshTaskDO task = task(11L, 2L);
        SessionRefreshTaskDO otherTenantTask = task(12L, 99L);
        when(sessionRefreshTaskManager.claim(List.of(11L, 12L)))
            .thenReturn(lease("claim-token", task, otherTenantTask));
        when(userMapper.selectIdsByIdsAndTenantId(List.of(2L, 99L), 0L))
            .thenReturn(List.of(2L));
        UserContext context2 = context(2L);
        SaSession session2 = sessionOf(context2);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.getSessionByLoginId(2L, false)).thenReturn(session2);

            roleService.refreshUserContexts(List.of(2L, 99L), 0L,
                Map.of(2L, List.of(11L), 99L, List.of(12L)));

            verify(session2).set(SaSession.USER, context2);
            verify(sessionRefreshTaskManager).complete(List.of(12L), "claim-token");
            verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
        }
    }

    @Test
    void shouldSkipRevokeCompensationWhenTaskLeaseWasStolen() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setRevokeRequired(1);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenReturn(false);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            roleService.retryPendingSessionRefreshTasks();

            verify(refreshTokenService, never()).revokeByUser(TARGET_USER_ID);
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), never());
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
            verify(sessionRefreshTaskManager, never())
                .recordFailure(any(SessionRefreshTaskDO.class), anyString(), anyBoolean());
        }
    }

    @Test
    void shouldPersistCompensationStageBeforeKickoutAndRevoke() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.REFRESH);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        AtomicBoolean stagePersisted = new AtomicBoolean();
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "claim-token"))
            .thenAnswer(invocation -> {
                stagePersisted.set(true);
                return true;
            });
        UserContext targetContext = context(TARGET_USER_ID);
        targetContext.setTenantId(3L);
        SaSession targetSession = sessionOf(targetContext);
        when(targetSession.getModel(SaSession.USER, UserContext.class))
            .thenThrow(new IllegalStateException("refresh failed"));
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            AtomicBoolean kickoutDone = new AtomicBoolean();
            AtomicBoolean revokeDone = new AtomicBoolean();
            stpUtil.when(() -> StpUtil.kickout(TARGET_USER_ID)).thenAnswer(invocation -> {
                assertTrue(stagePersisted.get());
                kickoutDone.set(true);
                return null;
            });
            doAnswer(invocation -> {
                assertTrue(stagePersisted.get());
                assertTrue(kickoutDone.get());
                revokeDone.set(true);
                return null;
            }).when(refreshTokenService).revokeByUser(TARGET_USER_ID);
            doAnswer(invocation -> {
                assertTrue(revokeDone.get());
                return null;
            }).when(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");

            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);

            roleService.retryPendingSessionRefreshTasks();

            verify(sessionRefreshTaskManager).markCompensationRequired(List.of(task),
                "claim-token");
            verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), times(1));
            verify(refreshTokenService, times(1)).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager, never())
                .recordFailure(any(SessionRefreshTaskDO.class), anyString(), anyBoolean());
        }
    }

    @Test
    void shouldInvalidateSessionForRefreshTaskAtPersistedCompensationStage() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.REFRESH);
        task.setRevokeRequired(2);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        AtomicBoolean claimChecked = new AtomicBoolean();
        when(sessionRefreshTaskManager.isClaimed(11L, "claim-token")).thenAnswer(invocation -> {
            claimChecked.set(true);
            return true;
        });
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(TARGET_USER_ID)).thenReturn(lock);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });
            AtomicBoolean kickoutDone = new AtomicBoolean();
            AtomicBoolean revokeDone = new AtomicBoolean();
            stpUtil.when(() -> StpUtil.kickout(TARGET_USER_ID)).thenAnswer(invocation -> {
                assertTrue(claimChecked.get());
                kickoutDone.set(true);
                return null;
            });
            doAnswer(invocation -> {
                assertTrue(kickoutDone.get());
                revokeDone.set(true);
                return null;
            }).when(refreshTokenService).revokeByUser(TARGET_USER_ID);
            doAnswer(invocation -> {
                assertTrue(revokeDone.get());
                return null;
            }).when(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");

            roleService.retryPendingSessionRefreshTasks();

            InOrder order = inOrder(refreshSessionStore, sessionRefreshTaskManager,
                refreshTokenService, lock);
            order.verify(refreshSessionStore).lockUserPolicy(TARGET_USER_ID);
            order.verify(sessionRefreshTaskManager).isClaimed(11L, "claim-token");
            order.verify(refreshTokenService).revokeByUser(TARGET_USER_ID);
            order.verify(sessionRefreshTaskManager).complete(List.of(11L), "claim-token");
            order.verify(lock).close();
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), times(1));
            assertTrue(kickoutDone.get());
            assertTrue(revokeDone.get());
            verify(sessionRefreshTaskManager, never()).markCompensationRequired(anyCollection(),
                anyString());
        }
    }

    @Test
    void shouldSkipCompensationSideEffectsWhenStagePersistenceFails() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.REFRESH);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "claim-token"))
            .thenReturn(false);
        UserContext targetContext = context(TARGET_USER_ID);
        targetContext.setTenantId(3L);
        SaSession targetSession = sessionOf(targetContext);
        when(targetSession.getModel(SaSession.USER, UserContext.class))
            .thenThrow(new IllegalStateException("refresh failed"));
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);

            roleService.retryPendingSessionRefreshTasks();

            verify(sessionRefreshTaskManager).markCompensationRequired(List.of(task),
                "claim-token");
            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID), never());
            verify(refreshTokenService, never()).revokeByUser(TARGET_USER_ID);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
            verify(sessionRefreshTaskManager, never())
                .recordFailure(any(SessionRefreshTaskDO.class), anyString(), anyBoolean());
        }
    }

    @Test
    void shouldRecordRevokeRetryWhenCompensationKickoutSucceedsAndRevokeFails() {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setTenantId(3L);
        task.setUserId(TARGET_USER_ID);
        task.setTaskType(SessionRefreshTaskTypeEnum.REFRESH);
        when(sessionRefreshTaskManager.claimPending(100))
            .thenReturn(lease("claim-token", task));
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "claim-token"))
            .thenReturn(true);
        UserContext targetContext = context(TARGET_USER_ID);
        targetContext.setTenantId(3L);
        SaSession targetSession = sessionOf(targetContext);
        when(targetSession.getModel(SaSession.USER, UserContext.class))
            .thenThrow(new IllegalStateException("refresh failed"));
        doThrow(new IllegalStateException("revoke failed")).when(refreshTokenService)
            .revokeByUser(TARGET_USER_ID);
        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantUtils.when(() -> {
                TenantUtils.execute(anyLong(), any(Runnable.class));
            })
                .thenAnswer(invocation -> {
                    ((Runnable) invocation.getArgument(1)).run();
                    return null;
                });

            stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
                .thenReturn(targetSession);

            roleService.retryPendingSessionRefreshTasks();

            stpUtil.verify(() -> StpUtil.kickout(TARGET_USER_ID));
            verify(sessionRefreshTaskManager).recordFailure(task, "claim-token", true);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        }
    }

    private static SessionRefreshTaskDO task(Long id, Long userId) {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(id);
        task.setUserId(userId);
        return task;
    }

    private static SessionRefreshTaskManager.ClaimLease lease(String token,
        SessionRefreshTaskDO... tasks) {
        return new SessionRefreshTaskManager.ClaimLease(token, List.of(tasks));
    }

}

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

package top.continew.admin.system.api;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.api.tenant.PackageMenuApi;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.mapper.LogMapper;
import top.continew.admin.system.mapper.MessageLogMapper;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.mapper.RoleDeptMapper;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.data.DataRuleConditionMapper;
import top.continew.admin.system.mapper.data.DataRuleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.mapper.user.UserPasswordHistoryMapper;
import top.continew.admin.system.mapper.user.UserSocialMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 租户数据清理的删除目标回归测试。
 *
 * <p>{@code clear()} 需要分别清理消息表与消息日志表，并按租户用户逐一切出会话。两处删除若误用
 * 同一个 Mapper 类型，消息日志表的数据会残留；会话未按用户切出则已签发的 Access Token 仍可访问。
 * 测试以纯 Mockito 构造实现类的全部构造器依赖，断言两个不同类型的 Mapper 各被删除一次、用户
 * 在事务提交后逐一被切出，锁定清理目标与字段类型。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class TenantDataApiClearTest {

    @Test
    void shouldDeleteMessageAndMessageLogOnce() {
        MessageMapper messageMapper = mock(MessageMapper.class);
        MessageLogMapper messageLogMapper = mock(MessageLogMapper.class);
        DataRuleMapper dataRuleMapper = mock(DataRuleMapper.class);
        DataRuleConditionMapper dataRuleConditionMapper = mock(DataRuleConditionMapper.class);
        RoleDataRuleMapper roleDataRuleMapper = mock(RoleDataRuleMapper.class);
        RoleDataFieldMapper roleDataFieldMapper = mock(RoleDataFieldMapper.class);
        // 文件列表为空时 clear() 不会调用 fileService.delete，避免进入真实文件删除逻辑
        FileService fileService = mock(FileService.class);
        when(fileService.list()).thenReturn(List.of());
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L, 2L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L, 2L), 0L))
            .thenReturn(Map.of(1L, List.of(11L), 2L, List.of(12L)));
        SessionRefreshTaskDO task1 = task(11L, 1L);
        SessionRefreshTaskDO task2 = task(12L, 2L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task1)));
        when(sessionRefreshTaskManager.claim(List.of(12L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-2", List.of(task2)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        when(sessionRefreshTaskManager.isClaimed(12L, "token-2")).thenReturn(true);
        when(sessionRefreshTaskManager.markCompensationRequired(anyCollection(), anyString()))
            .thenReturn(true);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        AtomicBoolean lockHeld = new AtomicBoolean();
        UserContextLock userContextLock = mock(UserContextLock.class);
        doAnswer(invocation -> {
            lockHeld.set(true);
            try {
                invocation.<Runnable>getArgument(1).run();
            } finally {
                lockHeld.set(false);
            }
            return null;
        }).when(userContextLock).execute(any(), any());
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenAnswer(invocation -> {
            assertTrue(lockHeld.get());
            return true;
        });
        when(sessionRefreshTaskManager.isClaimed(12L, "token-2")).thenAnswer(invocation -> {
            assertTrue(lockHeld.get());
            return true;
        });
        doAnswer(invocation -> {
            assertTrue(lockHeld.get());
            return null;
        }).when(refreshTokenService).revokeByUser(any());

        TenantDataApiForSystemImpl api = new TenantDataApiForSystemImpl(
            mock(PackageMenuApi.class), mock(TenantApi.class), mock(UserRoleService.class),
            fileService, mock(RoleMenuService.class), mock(DeptMapper.class),
            mock(RoleMapper.class), mock(RoleMenuMapper.class), dataRuleMapper,
            dataRuleConditionMapper, roleDataRuleMapper, roleDataFieldMapper,
            mock(LogMapper.class), messageMapper, messageLogMapper, mock(NoticeMapper.class),
            mock(RoleDeptMapper.class), userMapper, mock(UserPasswordHistoryMapper.class),
            mock(UserRoleMapper.class), mock(UserSocialMapper.class),
            mock(SessionInvalidationService.class), refreshTokenService,
            sessionRefreshTaskManager, userContextLock);

        // TenantContextHolder 是静态租户上下文，L1 单测不启动 Spring，需替换其取值；
        // 模拟活动事务，锁定“提交后才切出会话”的语义
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);
            stpUtil.when(() -> StpUtil.kickout(any())).thenAnswer(invocation -> {
                assertTrue(lockHeld.get());
                return null;
            });

            api.clear();

            stpUtil.verify(() -> StpUtil.kickout(1L), never());
            stpUtil.verify(() -> StpUtil.kickout(2L), never());

            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            stpUtil.verify(() -> StpUtil.kickout(1L));
            stpUtil.verify(() -> StpUtil.kickout(2L));
            verify(sessionRefreshTaskManager).complete(List.of(11L), "token-1");
            verify(sessionRefreshTaskManager).complete(List.of(12L), "token-2");
            verify(refreshTokenService).revokeByUser(1L);
            verify(refreshTokenService).revokeByUser(2L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verify(sessionRefreshTaskManager).isClaimed(11L, "token-1");
        verify(sessionRefreshTaskManager).isClaimed(12L, "token-2");

        verify(messageMapper, times(1)).delete(any());
        verify(messageLogMapper, times(1)).delete(any());
        verify(roleDataRuleMapper, times(1)).delete(any());
        verify(roleDataFieldMapper, times(1)).delete(any());
        verify(dataRuleConditionMapper, times(1)).delete(any());
        verify(dataRuleMapper, times(1)).delete(any());
    }

    @Test
    void shouldContinueKickoutRemainingUsersWhenFirstKickoutFails() {
        FileService fileService = mock(FileService.class);
        when(fileService.list()).thenReturn(List.of());
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L, 2L));
        SessionInvalidationService sessionInvalidationService = mock(
            SessionInvalidationService.class);
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L, 2L), 0L))
            .thenReturn(Map.of(1L, List.of(11L), 2L, List.of(12L)));
        SessionRefreshTaskDO task1 = task(11L, 1L);
        SessionRefreshTaskDO task2 = task(12L, 2L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task1)));
        when(sessionRefreshTaskManager.claim(List.of(12L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-2", List.of(task2)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        when(sessionRefreshTaskManager.isClaimed(12L, "token-2")).thenReturn(true);
        UserContextLock userContextLock = mock(UserContextLock.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(userContextLock).execute(any(), any());
        when(sessionRefreshTaskManager.markCompensationRequired(anyCollection(), anyString()))
            .thenReturn(true);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        TenantDataApiForSystemImpl api = new TenantDataApiForSystemImpl(
            mock(PackageMenuApi.class), mock(TenantApi.class), mock(UserRoleService.class),
            fileService, mock(RoleMenuService.class), mock(DeptMapper.class),
            mock(RoleMapper.class), mock(RoleMenuMapper.class), mock(DataRuleMapper.class),
            mock(DataRuleConditionMapper.class), mock(RoleDataRuleMapper.class),
            mock(RoleDataFieldMapper.class), mock(LogMapper.class), mock(MessageMapper.class),
            mock(MessageLogMapper.class), mock(NoticeMapper.class), mock(RoleDeptMapper.class),
            userMapper, mock(UserPasswordHistoryMapper.class), mock(UserRoleMapper.class),
            mock(UserSocialMapper.class), sessionInvalidationService, refreshTokenService,
            sessionRefreshTaskManager, userContextLock);
        IllegalStateException kickoutFailure = new IllegalStateException("kickout failed");
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);
            stpUtil.when(() -> StpUtil.kickout(1L)).thenThrow(kickoutFailure);

            api.clear();
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> synchronizations.forEach(TransactionSynchronization::afterCommit));

            assertSame(kickoutFailure, thrown);
            stpUtil.verify(() -> StpUtil.kickout(2L));
            verify(sessionRefreshTaskManager, never()).complete(List.of(11L), "token-1");
            verify(sessionRefreshTaskManager).complete(List.of(12L), "token-2");
            verify(sessionRefreshTaskManager).recordFailure(task1, "token-1", false);
            verify(refreshTokenService).revokeByUser(1L);
            verify(refreshTokenService).revokeByUser(2L);
            verify(sessionInvalidationService).invalidateTenant(0L);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldAttemptRevokeWhenKickoutFailsAndSuppressSecondFailure() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "token-1"))
            .thenReturn(true);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        IllegalStateException revokeFailure = new IllegalStateException("revoke failed");
        doThrow(revokeFailure).when(refreshTokenService).revokeByUser(1L);
        TenantDataApiForSystemImpl api = newApi(userMapper, refreshTokenService,
            sessionRefreshTaskManager, runningLock());
        IllegalStateException kickoutFailure = new IllegalStateException("kickout failed");
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);
            stpUtil.when(() -> StpUtil.kickout(1L)).thenThrow(kickoutFailure);

            api.clear();
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> synchronizations.forEach(TransactionSynchronization::afterCommit));

            assertSame(kickoutFailure, thrown);
            assertSame(revokeFailure, thrown.getSuppressed()[0]);
            verify(refreshTokenService).revokeByUser(1L);
            verify(sessionRefreshTaskManager).recordFailure(task, "token-1", false);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldSkipKickoutWhenLeaseWasLost() {
        FileService fileService = mock(FileService.class);
        when(fileService.list()).thenReturn(List.of());
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("stale-token", List.of(task)));
        when(sessionRefreshTaskManager.isClaimed(11L, "stale-token")).thenReturn(false);
        UserContextLock userContextLock = mock(UserContextLock.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(userContextLock).execute(any(), any());
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        TenantDataApiForSystemImpl api = new TenantDataApiForSystemImpl(
            mock(PackageMenuApi.class), mock(TenantApi.class), mock(UserRoleService.class),
            fileService, mock(RoleMenuService.class), mock(DeptMapper.class),
            mock(RoleMapper.class), mock(RoleMenuMapper.class), mock(DataRuleMapper.class),
            mock(DataRuleConditionMapper.class), mock(RoleDataRuleMapper.class),
            mock(RoleDataFieldMapper.class), mock(LogMapper.class), mock(MessageMapper.class),
            mock(MessageLogMapper.class), mock(NoticeMapper.class), mock(RoleDeptMapper.class),
            userMapper, mock(UserPasswordHistoryMapper.class), mock(UserRoleMapper.class),
            mock(UserSocialMapper.class), mock(SessionInvalidationService.class),
            refreshTokenService, sessionRefreshTaskManager, userContextLock);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            api.clear();
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            verify(userContextLock).execute(eq(1L), any());
            verify(sessionRefreshTaskManager).claim(List.of(11L));
            verify(sessionRefreshTaskManager).isClaimed(11L, "stale-token");
            stpUtil.verify(() -> StpUtil.kickout(1L), never());
            verify(sessionRefreshTaskManager, never()).complete(any(), any());
            verify(sessionRefreshTaskManager, never()).markCompensationRequired(anyCollection(),
                anyString());
            verify(sessionRefreshTaskManager, never()).recordFailure(any(), any(),
                anyBoolean());
            verify(refreshTokenService, never()).revokeByUser(any());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldOnlyRevokeWhenLeaseTaskIsAlreadyAtRevokeStage() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        task.setRevokeRequired(1);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        UserContextLock userContextLock = runningLock();
        TenantDataApiForSystemImpl api = newApi(userMapper, refreshTokenService,
            sessionRefreshTaskManager, userContextLock);
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            api.clear();
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            stpUtil.verify(() -> StpUtil.kickout(1L), never());
            verify(sessionRefreshTaskManager, never()).markCompensationRequired(anyCollection(),
                anyString());
            verify(refreshTokenService).revokeByUser(1L);
            verify(sessionRefreshTaskManager).complete(List.of(11L), "token-1");
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRecordRevokeRetryWhenKickoutSucceededAndRevokeFailed() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "token-1"))
            .thenReturn(true);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        IllegalStateException revokeFailure = new IllegalStateException("revoke failed");
        doThrow(revokeFailure).when(refreshTokenService).revokeByUser(1L);
        TenantDataApiForSystemImpl api = newApi(userMapper, refreshTokenService,
            sessionRefreshTaskManager, runningLock());
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            api.clear();
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> synchronizations.forEach(TransactionSynchronization::afterCommit));

            assertSame(revokeFailure, thrown);
            stpUtil.verify(() -> StpUtil.kickout(1L));
            verify(sessionRefreshTaskManager).recordFailure(task, "token-1", true);
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldSkipSideEffectsWhenCompensationStagePersistenceFails() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task)));
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenReturn(true);
        when(sessionRefreshTaskManager.markCompensationRequired(List.of(task), "token-1"))
            .thenReturn(false);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        TenantDataApiForSystemImpl api = newApi(userMapper, refreshTokenService,
            sessionRefreshTaskManager, runningLock());
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            api.clear();
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            stpUtil.verify(() -> StpUtil.kickout(1L), never());
            verify(refreshTokenService, never()).revokeByUser(any());
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
            verify(sessionRefreshTaskManager, never()).recordFailure(any(), any(),
                anyBoolean());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldRecordLeaseFailureWhenActiveLeaseCheckThrows() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByTenantId(any())).thenReturn(List.of(1L));
        SessionRefreshTaskManager sessionRefreshTaskManager = mock(
            SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.scheduleInvalidate(List.of(1L), 0L))
            .thenReturn(Map.of(1L, List.of(11L)));
        SessionRefreshTaskDO task = task(11L, 1L);
        when(sessionRefreshTaskManager.claim(List.of(11L)))
            .thenReturn(new SessionRefreshTaskManager.ClaimLease("token-1", List.of(task)));
        IllegalStateException leaseFailure = new IllegalStateException("lease check failed");
        when(sessionRefreshTaskManager.isClaimed(11L, "token-1")).thenThrow(leaseFailure);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        TenantDataApiForSystemImpl api = newApi(userMapper, refreshTokenService,
            sessionRefreshTaskManager, runningLock());
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<TenantContextHolder> tenantContextHolder =
            mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            api.clear();
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> synchronizations.forEach(TransactionSynchronization::afterCommit));

            assertSame(leaseFailure, thrown);
            verify(sessionRefreshTaskManager).recordFailure(task, "token-1", false);
            stpUtil.verify(() -> StpUtil.kickout(1L), never());
            verify(refreshTokenService, never()).revokeByUser(any());
            verify(sessionRefreshTaskManager, never()).complete(anyCollection(), anyString());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private static UserContextLock runningLock() {
        UserContextLock userContextLock = mock(UserContextLock.class);
        doAnswer(invocation -> {
            invocation.<Runnable>getArgument(1).run();
            return null;
        }).when(userContextLock).execute(any(), any());
        return userContextLock;
    }

    private static TenantDataApiForSystemImpl newApi(UserMapper userMapper,
        RefreshTokenService refreshTokenService,
        SessionRefreshTaskManager sessionRefreshTaskManager,
        UserContextLock userContextLock) {
        FileService fileService = mock(FileService.class);
        when(fileService.list()).thenReturn(List.of());
        return new TenantDataApiForSystemImpl(mock(PackageMenuApi.class),
            mock(TenantApi.class), mock(UserRoleService.class), fileService,
            mock(RoleMenuService.class), mock(DeptMapper.class), mock(RoleMapper.class),
            mock(RoleMenuMapper.class), mock(DataRuleMapper.class),
            mock(DataRuleConditionMapper.class), mock(RoleDataRuleMapper.class),
            mock(RoleDataFieldMapper.class), mock(LogMapper.class), mock(MessageMapper.class),
            mock(MessageLogMapper.class), mock(NoticeMapper.class), mock(RoleDeptMapper.class),
            userMapper, mock(UserPasswordHistoryMapper.class), mock(UserRoleMapper.class),
            mock(UserSocialMapper.class), mock(SessionInvalidationService.class),
            refreshTokenService, sessionRefreshTaskManager, userContextLock);
    }

    private static SessionRefreshTaskDO task(Long id, Long userId) {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(id);
        task.setUserId(userId);
        return task;
    }
}

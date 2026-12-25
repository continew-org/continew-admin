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

package top.continew.admin.system.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;
import top.continew.admin.system.mapper.SessionRefreshTaskMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 会话刷新补偿任务管理测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class SessionRefreshTaskManagerTest {

    @Test
    void shouldSkipSchedulingWhenUserIdsEmpty() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);

        manager.schedule(List.of(), 1L);
        manager.schedule(null, 1L);

        verify(mapper, never()).insert(any(SessionRefreshTaskDO.class));
    }

    @Test
    void shouldScheduleDistinctUsersAndReturnTaskIdsByUser() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        AtomicLong ids = new AtomicLong(100L);
        doAnswer(invocation -> {
            invocation.<SessionRefreshTaskDO>getArgument(0).setId(ids.incrementAndGet());
            return 1;
        }).when(mapper).insert(any(SessionRefreshTaskDO.class));
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        LocalDateTime before = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusSeconds(1);

        Map<Long, List<Long>> taskIdsByUser = manager.schedule(List.of(2L, 2L, 3L), null);

        assertThat(taskIdsByUser).containsOnlyKeys(2L, 3L)
            .containsEntry(2L, List.of(101L))
            .containsEntry(3L, List.of(102L));
        ArgumentCaptor<SessionRefreshTaskDO> captor =
            ArgumentCaptor.forClass(SessionRefreshTaskDO.class);
        verify(mapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(SessionRefreshTaskDO::getUserId)
            .containsExactly(2L, 3L);
        assertThat(captor.getAllValues()).allSatisfy(task -> {
            assertThat(task.getTenantId()).isZero();
            assertThat(task.getTaskType()).isEqualTo(SessionRefreshTaskTypeEnum.REFRESH);
            assertThat(task.getRetryCount()).isZero();
            assertThat(task.getRevokeRequired()).isZero();
            assertThat(task.getNextRetryTime()).isAfter(before);
        });
    }

    @Test
    void shouldScheduleInvalidateTaskTypeForTenantClear() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        AtomicLong ids = new AtomicLong(200L);
        doAnswer(invocation -> {
            invocation.<SessionRefreshTaskDO>getArgument(0).setId(ids.incrementAndGet());
            return 1;
        }).when(mapper).insert(any(SessionRefreshTaskDO.class));
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);

        Map<Long, List<Long>> taskIdsByUser =
            manager.scheduleInvalidate(List.of(5L), 3L);

        assertThat(taskIdsByUser).containsEntry(5L, List.of(201L));
        ArgumentCaptor<SessionRefreshTaskDO> captor =
            ArgumentCaptor.forClass(SessionRefreshTaskDO.class);
        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getTaskType())
            .isEqualTo(SessionRefreshTaskTypeEnum.INVALIDATE);
        assertThat(captor.getValue().getTenantId()).isEqualTo(3L);
    }

    @Test
    void shouldListPendingTasks() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        List<SessionRefreshTaskDO> pending = List.of(new SessionRefreshTaskDO());
        when(mapper.selectPending(any(LocalDateTime.class), eq(50))).thenReturn(pending);

        assertThat(manager.listPending(50)).isSameAs(pending);
        verify(mapper).selectPending(any(LocalDateTime.class), eq(50));
    }

    @Test
    void shouldAtomicallyClaimPendingTasksWithLease() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        SessionRefreshTaskDO candidate = task(21L, 2L);
        SessionRefreshTaskDO claimed = task(21L, 2L);
        claimed.setRetryCount(0);
        when(mapper.selectPending(any(LocalDateTime.class), eq(50)))
            .thenReturn(List.of(candidate));
        when(mapper.selectClaimed(anyString(), any(LocalDateTime.class)))
            .thenReturn(List.of(claimed));
        LocalDateTime before = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);

        SessionRefreshTaskManager.ClaimLease lease = manager.claimPending(50);

        assertThat(lease.isEmpty()).isFalse();
        assertThat(lease.token()).isNotBlank();
        assertThat(lease.taskIds()).containsExactly(21L);
        assertThat(lease.taskIdsForUser(2L)).containsExactly(21L);
        ArgumentCaptor<LocalDateTime> claimUntilCaptor =
            ArgumentCaptor.forClass(LocalDateTime.class);
        ArgumentCaptor<LocalDateTime> nowCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).claimTasks(eq(List.of(21L)), eq(lease.token()),
            claimUntilCaptor.capture(), nowCaptor.capture());
        assertThat(claimUntilCaptor.getValue())
            .isBetween(before.plusSeconds(299), LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID)
                .plusSeconds(301));
        verify(mapper).selectClaimed(lease.token(), nowCaptor.getValue());
    }

    @Test
    void shouldReturnEmptyLeaseWhenPendingTasksDisappear() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.selectPending(any(LocalDateTime.class), eq(50))).thenReturn(List.of());
        when(mapper.claimTasks(any(), anyString(), any(LocalDateTime.class),
            any(LocalDateTime.class))).thenReturn(0);
        when(mapper.selectClaimed(anyString(), any(LocalDateTime.class)))
            .thenReturn(List.of());

        SessionRefreshTaskManager.ClaimLease pendingLease = manager.claimPending(50);
        SessionRefreshTaskManager.ClaimLease explicitLease = manager.claim(List.of());

        assertThat(pendingLease).isEqualTo(SessionRefreshTaskManager.ClaimLease.empty());
        assertThat(explicitLease.isEmpty()).isTrue();
        verify(mapper, never()).claimTasks(any(), anyString(), any(), any());
    }

    @Test
    void shouldClaimOnlyDistinctRequestedTaskIds() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.selectClaimed(anyString(), any(LocalDateTime.class)))
            .thenReturn(List.of(task(3L, 1L), task(4L, 1L)));

        SessionRefreshTaskManager.ClaimLease lease = manager.claim(List.of(3L, 4L, 3L));

        assertThat(lease.taskIds()).containsExactly(3L, 4L);
        verify(mapper).claimTasks(eq(List.of(3L, 4L)), eq(lease.token()),
            any(LocalDateTime.class), any(LocalDateTime.class));
        verify(mapper).selectClaimed(eq(lease.token()), any(LocalDateTime.class));
    }

    @Test
    void shouldCheckClaimedStateByToken() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.countClaimed(eq(11L), eq("token"), any(LocalDateTime.class)))
            .thenReturn(1);

        assertThat(manager.isClaimed(11L, "token")).isTrue();
        assertThat(manager.isClaimed(11L, " ")).isFalse();
        assertThat(manager.isClaimed(null, "token")).isFalse();
        verify(mapper, times(1)).countClaimed(any(), anyString(), any(LocalDateTime.class));
    }

    @Test
    void shouldCompleteClaimedTasksWithToken() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);

        manager.complete(null, "token");
        manager.complete(List.of(3L, 4L), " ");
        manager.complete(List.of(3L, 4L, 3L), "token");

        verify(mapper).completePending(List.of(3L, 4L), "token");
        verify(mapper, never()).completePending(List.of(), "token");
    }

    @Test
    void shouldRecordFailureWithClaimTokenAndRetryDelay() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        SessionRefreshTaskDO task = task(11L, 1L);
        task.setRetryCount(0);
        LocalDateTime beforeFailure = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);

        manager.recordFailure(task, "token", false);

        ArgumentCaptor<LocalDateTime> retryTimeCaptor =
            ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).recordFailure(eq(11L), eq("token"), retryTimeCaptor.capture(), eq(0));
        assertThat(retryTimeCaptor.getValue()).isBetween(beforeFailure.plusSeconds(29),
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).plusSeconds(31));
    }

    @Test
    void shouldPersistRevokeRequiredAndBackoffUpToMaximumDelay() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        SessionRefreshTaskDO task = task(12L, 1L);
        task.setRetryCount(10);

        LocalDateTime beforeFailure = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        manager.recordFailure(task, "token", true);

        ArgumentCaptor<LocalDateTime> retryTimeCaptor =
            ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).recordFailure(eq(12L), eq("token"), retryTimeCaptor.capture(), eq(1));
        assertThat(retryTimeCaptor.getValue()).isBetween(beforeFailure.plusSeconds(299),
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).plusSeconds(301));
    }

    @Test
    void shouldMarkCompensationStageUnderActiveLease() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        SessionRefreshTaskDO locked3 = lockedTask(3L, "token", 0);
        SessionRefreshTaskDO locked4 = lockedTask(4L, "token", 0);
        when(mapper.selectByIdsForUpdate(List.of(3L, 4L)))
            .thenReturn(List.of(locked3, locked4));
        when(mapper.markCompensationRequired(eq(List.of(3L, 4L)), eq("token"),
            any(LocalDateTime.class))).thenReturn(2);

        boolean marked = manager.markCompensationRequired(
            List.of(task(3L, 1L), task(4L, 1L), task(3L, 1L)), "token");

        assertThat(marked).isTrue();
        verify(mapper).markCompensationRequired(eq(List.of(3L, 4L)), eq("token"),
            any(LocalDateTime.class));
        assertThat(manager.markCompensationRequired(List.of(), "token")).isFalse();
        assertThat(manager.markCompensationRequired(List.of(task(3L, 1L)), " ")).isFalse();
    }

    @Test
    void shouldRejectPartialCompensationStageWithoutUpdatingAnyTask() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.selectByIdsForUpdate(List.of(3L, 4L)))
            .thenReturn(List.of(lockedTask(3L, "token", 0)));

        boolean marked = manager.markCompensationRequired(List.of(task(3L, 1L), task(4L, 1L)),
            "token");

        assertThat(marked).isFalse();
        verify(mapper, never()).markCompensationRequired(anyCollection(), anyString(),
            any(LocalDateTime.class));
    }

    @Test
    void shouldRejectCompensationStageWhenTaskAlreadyRevokeOnlyOrLeaseInactive() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.selectByIdsForUpdate(List.of(3L, 4L)))
            .thenReturn(List.of(lockedTask(3L, "token", 0), lockedTask(4L, "token", 1)));

        assertThat(manager.markCompensationRequired(List.of(task(3L, 1L), task(4L, 1L)),
            "token")).isFalse();
        SessionRefreshTaskDO expired = lockedTask(3L, "token", 0);
        expired.setClaimUntil(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1));
        when(mapper.selectByIdsForUpdate(List.of(3L))).thenReturn(List.of(expired));
        assertThat(manager.markCompensationRequired(List.of(task(3L, 1L)), "token")).isFalse();
        SessionRefreshTaskDO staleToken = lockedTask(3L, "other-token", 0);
        when(mapper.selectByIdsForUpdate(List.of(3L))).thenReturn(List.of(staleToken));
        assertThat(manager.markCompensationRequired(List.of(task(3L, 1L)), "token")).isFalse();
        verify(mapper, never()).markCompensationRequired(anyCollection(), anyString(),
            any(LocalDateTime.class));
    }

    @Test
    void shouldRollbackCompensationStageWhenUpdateCountMismatches() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        when(mapper.selectByIdsForUpdate(List.of(3L)))
            .thenReturn(List.of(lockedTask(3L, "token", 0)));
        when(mapper.markCompensationRequired(eq(List.of(3L)), eq("token"),
            any(LocalDateTime.class))).thenReturn(0);

        List<SessionRefreshTaskDO> tasks = List.of(task(3L, 1L));
        assertThatThrownBy(() -> manager.markCompensationRequired(tasks, "token"))
            .isInstanceOf(IllegalStateException.class);
    }

    private static SessionRefreshTaskDO lockedTask(Long id,
        String claimToken,
        int revokeRequired) {
        SessionRefreshTaskDO task = task(id, 1L);
        task.setClaimToken(claimToken);
        task.setClaimUntil(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).plusMinutes(1));
        task.setRevokeRequired(revokeRequired);
        return task;
    }

    private static SessionRefreshTaskDO task(Long id, Long userId) {
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(id);
        task.setUserId(userId);
        return task;
    }
}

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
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
        LocalDateTime before = LocalDateTime.now().minusSeconds(1);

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
    void shouldDelegatePendingTaskOperationsToMapper() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        List<SessionRefreshTaskDO> pending = List.of(new SessionRefreshTaskDO());
        when(mapper.selectPending(any(LocalDateTime.class), eq(50))).thenReturn(pending);
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(11L);
        task.setRetryCount(0);

        assertThat(manager.listPending(50)).isSameAs(pending);
        LocalDateTime beforeFailure = LocalDateTime.now();
        manager.recordFailure(task);
        manager.complete(null);
        manager.complete(List.of(3L, 4L, 3L));

        verify(mapper).selectPending(any(LocalDateTime.class), eq(50));
        ArgumentCaptor<LocalDateTime> retryTimeCaptor =
            ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).recordFailure(eq(11L), retryTimeCaptor.capture());
        assertThat(retryTimeCaptor.getValue()).isBetween(beforeFailure.plusSeconds(29),
            LocalDateTime.now().plusSeconds(31));
        verify(mapper).completePending(List.of(3L, 4L));
        verify(mapper, never()).completePending(List.of());
    }

    @Test
    void shouldBackoffRetryTimeUpToMaximumDelay() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        SessionRefreshTaskDO task = new SessionRefreshTaskDO();
        task.setId(12L);
        task.setRetryCount(10);

        LocalDateTime beforeFailure = LocalDateTime.now();
        manager.recordFailure(task);

        ArgumentCaptor<LocalDateTime> retryTimeCaptor =
            ArgumentCaptor.forClass(LocalDateTime.class);
        verify(mapper).recordFailure(eq(12L), retryTimeCaptor.capture());
        assertThat(retryTimeCaptor.getValue()).isBetween(beforeFailure.plusSeconds(299),
            LocalDateTime.now().plusSeconds(301));
    }
}

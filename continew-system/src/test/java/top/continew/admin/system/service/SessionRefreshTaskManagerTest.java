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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.system.mapper.SessionRefreshTaskMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;

import java.util.List;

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
    void shouldScheduleDistinctUsersWithDefaultTenant() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);

        manager.schedule(List.of(2L, 2L, 3L), null);

        ArgumentCaptor<SessionRefreshTaskDO> captor =
            ArgumentCaptor.forClass(SessionRefreshTaskDO.class);
        verify(mapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues()).extracting(SessionRefreshTaskDO::getUserId)
            .containsExactly(2L, 3L);
        assertThat(captor.getAllValues()).allSatisfy(task -> {
            assertThat(task.getTenantId()).isZero();
            assertThat(task.getRetryCount()).isZero();
        });
    }

    @Test
    void shouldDelegatePendingTaskOperationsToMapper() {
        SessionRefreshTaskMapper mapper = mock(SessionRefreshTaskMapper.class);
        SessionRefreshTaskManager manager = new SessionRefreshTaskManager(mapper);
        List<SessionRefreshTaskDO> pending = List.of(new SessionRefreshTaskDO());
        when(mapper.selectPending(anyInt())).thenReturn(pending);

        assertThat(manager.listPending(50)).isSameAs(pending);
        manager.recordFailure(11L);
        manager.complete(null, 2L);
        manager.complete(3L, 4L);

        verify(mapper).selectPending(50);
        verify(mapper).recordFailure(11L);
        verify(mapper).completePending(0L, 2L);
        verify(mapper).completePending(3L, 4L);
    }
}

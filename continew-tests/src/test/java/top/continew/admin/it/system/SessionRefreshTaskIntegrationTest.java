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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.Arrays;
import java.util.List;

/**
 * 会话刷新补偿任务持久化集成测试（L2）
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class SessionRefreshTaskIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;

    @Autowired
    private SessionRefreshTaskManager sessionRefreshTaskManager;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final Long probeUserId = 900_000_000_000L + System.nanoTime() % 1_000_000_000L;

    @AfterEach
    void removeProbeTasks() {
        jdbcTemplate.update("DELETE FROM sys_session_refresh_task WHERE user_id = ?",
            probeUserId);
    }

    @Test
    void shouldPersistRetryAndCompletePendingTask() {
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> sessionRefreshTaskManager
            .schedule(Arrays.asList(probeUserId, probeUserId, null), null));

        List<SessionRefreshTaskDO> pending = sessionRefreshTaskManager.listPending(1000).stream()
            .filter(task -> probeUserId.equals(task.getUserId()))
            .toList();
        assertThat(pending).hasSize(1);
        SessionRefreshTaskDO task = pending.get(0);
        assertThat(task.getId()).isNotNull();
        assertThat(task.getTenantId()).isZero();
        assertThat(task.getRetryCount()).isZero();
        assertThat(task.getCreateTime()).isNotNull();

        sessionRefreshTaskManager.recordFailure(task.getId());
        Integer retryCount = jdbcTemplate.queryForObject(
            "SELECT retry_count FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            task.getId());
        assertThat(retryCount).isEqualTo(1);

        sessionRefreshTaskManager.complete(task.getTenantId(), probeUserId);
        Long deleted = jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_session_refresh_task WHERE id = ?", Long.class, task.getId());
        assertThat(deleted).isEqualTo(task.getId());
        assertThat(sessionRefreshTaskManager.listPending(1000))
            .noneMatch(item -> probeUserId.equals(item.getUserId()));
    }

    @Test
    void shouldRollbackScheduledTaskWhenTransactionFails() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        assertThatThrownBy(() -> transactionTemplate.executeWithoutResult(status -> {
            sessionRefreshTaskManager.schedule(List.of(probeUserId), DEFAULT_TENANT_ID);
            throw new IllegalStateException("rollback probe");
        })).isInstanceOf(IllegalStateException.class).hasMessage("rollback probe");

        Integer rowCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_session_refresh_task WHERE user_id = ?", Integer.class,
            probeUserId);
        assertThat(rowCount).isZero();
    }
}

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.spy;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;
import top.continew.admin.system.mapper.SessionRefreshTaskMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;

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
    private SessionRefreshTaskMapper sessionRefreshTaskMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private SqlSessionTemplate sqlSessionTemplate;

    @Autowired
    private DataSource dataSource;

    private final Long probeUserId = 900_000_000_000L + System.nanoTime() % 1_000_000_000L;

    @AfterEach
    void removeProbeTasks() {
        jdbcTemplate.update("DELETE FROM sys_session_refresh_task WHERE user_id = ?",
            probeUserId);
    }

    @Test
    void shouldPersistRetryAndCompletePendingTask() {
        Map<Long, List<Long>> taskIdsByUser = scheduleInDefaultTenant(
            Arrays.asList(probeUserId, probeUserId, null));
        assertThat(taskIdsByUser).containsOnlyKeys(probeUserId);
        assertThat(taskIdsByUser.get(probeUserId)).hasSize(1);

        List<SessionRefreshTaskDO> pending = sessionRefreshTaskManager.listPending(1000).stream()
            .filter(task -> probeUserId.equals(task.getUserId()))
            .toList();
        assertThat(pending).hasSize(1);
        SessionRefreshTaskDO task = pending.get(0);
        assertThat(task.getId()).isNotNull();
        assertThat(task.getTenantId()).isZero();
        assertThat(task.getTaskType()).isEqualTo(SessionRefreshTaskTypeEnum.REFRESH);
        assertThat(task.getRetryCount()).isZero();
        assertThat(task.getNextRetryTime()).isNotNull();
        assertThat(task.getCreateTime()).isNotNull();

        SessionRefreshTaskManager.ClaimLease firstLease =
            sessionRefreshTaskManager.claim(List.of(task.getId()));
        assertThat(firstLease.taskIds()).containsExactly(task.getId());
        sessionRefreshTaskManager.recordFailure(task, firstLease.token(), false);
        Integer retryCount = jdbcTemplate.queryForObject(
            "SELECT retry_count FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            task.getId());
        assertThat(retryCount).isEqualTo(1);
        assertThat(sessionRefreshTaskManager.listPending(1000))
            .noneMatch(item -> task.getId().equals(item.getId()));
        assertThat(sessionRefreshTaskManager.claim(List.of(task.getId())).isEmpty()).isTrue();

        sessionRefreshTaskMapper.update(null, Wrappers.<SessionRefreshTaskDO>lambdaUpdate()
            .set(SessionRefreshTaskDO::getNextRetryTime,
                LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1))
            .eq(SessionRefreshTaskDO::getId, task.getId()));
        assertThat(sessionRefreshTaskManager.listPending(1000))
            .extracting(SessionRefreshTaskDO::getId).contains(task.getId());

        SessionRefreshTaskManager.ClaimLease secondLease =
            sessionRefreshTaskManager.claim(List.of(task.getId()));
        assertThat(secondLease.taskIds()).containsExactly(task.getId());
        sessionRefreshTaskManager.complete(List.of(task.getId()), secondLease.token());
        Long deleted = jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_session_refresh_task WHERE id = ?", Long.class, task.getId());
        assertThat(deleted).isEqualTo(task.getId());
        assertThat(sessionRefreshTaskManager.listPending(1000))
            .noneMatch(item -> probeUserId.equals(item.getUserId()));
    }

    @Test
    void shouldCompleteOnlyGivenTaskIdsWithoutClearingNewerTasksForSameUser() {
        List<Long> firstTaskIds = scheduleInDefaultTenant(List.of(probeUserId))
            .get(probeUserId);
        List<Long> secondTaskIds = scheduleInDefaultTenant(List.of(probeUserId))
            .get(probeUserId);
        assertThat(firstTaskIds).hasSize(1);
        assertThat(secondTaskIds).hasSize(1);
        assertThat(firstTaskIds).doesNotContainAnyElementsOf(secondTaskIds);

        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(firstTaskIds);
        assertThat(lease.taskIds()).containsExactlyElementsOf(firstTaskIds);
        sessionRefreshTaskManager.complete(firstTaskIds, lease.token());

        List<Long> pendingIds = sessionRefreshTaskManager.listPending(1000).stream()
            .filter(task -> probeUserId.equals(task.getUserId()))
            .map(SessionRefreshTaskDO::getId)
            .toList();
        assertThat(pendingIds).containsExactlyElementsOf(secondTaskIds);
    }

    private Map<Long, List<Long>> scheduleInDefaultTenant(List<Long> userIds) {
        AtomicReference<Map<Long, List<Long>>> result = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID,
            () -> result.set(sessionRefreshTaskManager.schedule(userIds, DEFAULT_TENANT_ID)));
        return result.get();
    }

    @Test
    void shouldReclaimExpiredLeaseAndRejectStaleToken() {
        Long taskId = scheduleInDefaultTenant(List.of(probeUserId)).get(probeUserId).get(0);
        SessionRefreshTaskManager.ClaimLease firstLease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        assertThat(firstLease.taskIds()).containsExactly(taskId);
        assertThat(sessionRefreshTaskManager.claim(List.of(taskId)).isEmpty()).isTrue();

        jdbcTemplate.update(
            "UPDATE sys_session_refresh_task SET claim_until = ? WHERE id = ?",
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), taskId);
        SessionRefreshTaskManager.ClaimLease secondLease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        assertThat(secondLease.taskIds()).containsExactly(taskId);
        assertThat(secondLease.token()).isNotEqualTo(firstLease.token());

        SessionRefreshTaskDO task = sessionRefreshTaskMapper.selectById(taskId);
        sessionRefreshTaskManager.complete(List.of(taskId), firstLease.token());
        Long staleDeleted = jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_session_refresh_task WHERE id = ?", Long.class, taskId);
        assertThat(staleDeleted).isZero();

        sessionRefreshTaskManager.recordFailure(task, secondLease.token(), true);
        Map<String, Object> failureState = jdbcTemplate.queryForMap(
            "SELECT retry_count, revoke_required, claim_token FROM sys_session_refresh_task WHERE id = ?",
            taskId);
        assertThat(failureState).containsEntry("retry_count", 1)
            .containsEntry("revoke_required", 1)
            .containsKey("claim_token");
        assertThat(failureState.get("claim_token")).isNull();

        jdbcTemplate.update(
            "UPDATE sys_session_refresh_task SET next_retry_time = ? WHERE id = ?",
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), taskId);
        SessionRefreshTaskManager.ClaimLease revokeLease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        SessionRefreshTaskDO claimed = sessionRefreshTaskMapper.selectById(taskId);
        assertThat(claimed.getRevokeRequired()).isEqualTo(1);
        sessionRefreshTaskManager.complete(List.of(taskId), revokeLease.token());
        Long deleted = jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_session_refresh_task WHERE id = ?", Long.class, taskId);
        assertThat(deleted).isEqualTo(taskId);
    }

    @Test
    void shouldPersistAndResumeCompensationStage() {
        Long taskId = scheduleInDefaultTenant(List.of(probeUserId)).get(probeUserId).get(0);
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        assertThat(sessionRefreshTaskManager.markCompensationRequired(lease.tasks(),
            lease.token())).isTrue();
        Integer stage = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            taskId);
        assertThat(stage).isEqualTo(2);

        SessionRefreshTaskDO task = sessionRefreshTaskMapper.selectById(taskId);
        sessionRefreshTaskManager.recordFailure(task, lease.token(), false);
        Integer preservedStage = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            taskId);
        assertThat(preservedStage).isEqualTo(2);

        jdbcTemplate.update(
            "UPDATE sys_session_refresh_task SET next_retry_time = ? WHERE id = ?",
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), taskId);
        SessionRefreshTaskManager.ClaimLease secondLease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        assertThat(secondLease.tasks()).hasSize(1);
        SessionRefreshTaskDO secondLeaseTask = secondLease.tasks().get(0);
        assertThat(secondLeaseTask.getRevokeRequired()).isEqualTo(2);
        sessionRefreshTaskManager.recordFailure(secondLeaseTask, secondLease.token(), true);
        Integer revokeStage = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            taskId);
        assertThat(revokeStage).isEqualTo(1);

        jdbcTemplate.update(
            "UPDATE sys_session_refresh_task SET next_retry_time = ? WHERE id = ?",
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), taskId);
        SessionRefreshTaskManager.ClaimLease revokeLease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        assertThat(revokeLease.tasks()).hasSize(1);
        assertThat(revokeLease.tasks().get(0).getRevokeRequired()).isEqualTo(1);
        assertThat(sessionRefreshTaskManager.markCompensationRequired(revokeLease.tasks(),
            revokeLease.token())).isFalse();
    }

    @Test
    void shouldRejectMixedStageCompensationMarkWithoutPartialUpdate() {
        List<Long> firstIds = scheduleInDefaultTenant(List.of(probeUserId))
            .get(probeUserId);
        Long firstTaskId = firstIds.get(0);
        SessionRefreshTaskManager.ClaimLease firstLease =
            sessionRefreshTaskManager.claim(List.of(firstTaskId));
        assertThat(sessionRefreshTaskManager.markCompensationRequired(firstLease.tasks(),
            firstLease.token())).isTrue();
        SessionRefreshTaskDO firstTask = sessionRefreshTaskMapper.selectById(firstTaskId);
        sessionRefreshTaskManager.recordFailure(firstTask, firstLease.token(), true);
        Integer firstStage = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            firstTaskId);
        assertThat(firstStage).isEqualTo(1);

        Long secondTaskId = scheduleInDefaultTenant(List.of(probeUserId))
            .get(probeUserId)
            .get(0);
        jdbcTemplate.update(
            "UPDATE sys_session_refresh_task SET next_retry_time = ? WHERE id IN (?, ?)",
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), firstTaskId,
            secondTaskId);
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(List.of(firstTaskId, secondTaskId));
        assertThat(lease.taskIds()).containsExactlyInAnyOrder(firstTaskId, secondTaskId);

        assertThat(sessionRefreshTaskManager.markCompensationRequired(lease.tasks(),
            lease.token())).isFalse();

        Integer firstStageAfter = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            firstTaskId);
        Integer secondStageAfter = jdbcTemplate.queryForObject(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id = ?", Integer.class,
            secondTaskId);
        assertThat(firstStageAfter).isEqualTo(1);
        assertThat(secondStageAfter).isZero();
    }

    @Test
    void shouldWaitForTaskRowLockBeforeValidatingClaimToken() throws Exception {
        Long taskId = scheduleInDefaultTenant(List.of(probeUserId)).get(probeUserId).get(0);
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection lockConnection = openRootConnection();
            Connection monitorConnection = openRootConnection()) {
            lockConnection.setAutoCommit(false);
            long blockingConnectionId = connectionId(lockConnection);
            lockTaskRowForUpdate(lockConnection, taskId);
            Future<Boolean> markFuture = executor.submit(
                () -> sessionRefreshTaskManager.markCompensationRequired(lease.tasks(),
                    lease.token()));
            awaitRecordLockWaiters(monitorConnection, taskId, blockingConnectionId, markFuture);

            updateTask(lockConnection,
                "UPDATE sys_session_refresh_task SET claim_token = ? WHERE id = ?",
                "other-token", taskId);
            lockConnection.commit();
            assertThat(markFuture.get(10, TimeUnit.SECONDS)).isFalse();
        } finally {
            executor.shutdownNow();
        }
        Map<String, Object> state = jdbcTemplate.queryForMap(
            "SELECT revoke_required, claim_token FROM sys_session_refresh_task WHERE id = ?",
            taskId);
        assertThat(state).containsEntry("revoke_required", 0)
            .containsEntry("claim_token", "other-token");
    }

    @Test
    void shouldRejectCompensationWhenLeaseExpiresDuringRowLockWait() throws Exception {
        Long taskId = scheduleInDefaultTenant(List.of(probeUserId)).get(probeUserId).get(0);
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(List.of(taskId));
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection lockConnection = openRootConnection();
            Connection monitorConnection = openRootConnection()) {
            lockConnection.setAutoCommit(false);
            long blockingConnectionId = connectionId(lockConnection);
            lockTaskRowForUpdate(lockConnection, taskId);
            Future<Boolean> markFuture = executor.submit(
                () -> sessionRefreshTaskManager.markCompensationRequired(lease.tasks(),
                    lease.token()));
            awaitRecordLockWaiters(monitorConnection, taskId, blockingConnectionId, markFuture);

            updateTask(lockConnection,
                "UPDATE sys_session_refresh_task SET claim_until = ? WHERE id = ?",
                LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1), taskId);
            lockConnection.commit();
            assertThat(markFuture.get(10, TimeUnit.SECONDS)).isFalse();
        } finally {
            executor.shutdownNow();
        }
        Map<String, Object> state = jdbcTemplate.queryForMap(
            "SELECT revoke_required, claim_token FROM sys_session_refresh_task WHERE id = ?",
            taskId);
        assertThat(state).containsEntry("revoke_required", 0)
            .containsEntry("claim_token", lease.token());
    }

    @Test
    void shouldRollbackBatchCompensationStageWhenUpdateCountMismatches() {
        List<Long> taskIds = scheduleInDefaultTenant(List.of(probeUserId)).get(probeUserId);
        Long firstTaskId = taskIds.get(0);
        Long secondTaskId = scheduleInDefaultTenant(List.of(probeUserId))
            .get(probeUserId)
            .get(0);
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(List.of(firstTaskId, secondTaskId));
        SessionRefreshTaskMapper interceptingMapper = spy(sessionRefreshTaskMapper);
        doAnswer(invocation -> {
            List<Long> ids = invocation.getArgument(0);
            String claimToken = invocation.getArgument(1);
            LocalDateTime now = invocation.getArgument(2);
            int realCount = sqlSessionTemplate.update(
                "top.continew.admin.system.mapper.SessionRefreshTaskMapper"
                    + ".markCompensationRequired",
                Map.of("taskIds", ids, "claimToken", claimToken, "now", now));
            assertThat(realCount).isEqualTo(2);
            return realCount - 1;
        }).when(interceptingMapper).markCompensationRequired(anyCollection(),
            eq(lease.token()), any(LocalDateTime.class));

        SessionRefreshTaskManager targetManager =
            AopTestUtils.getTargetObject(sessionRefreshTaskManager);
        Object originalMapper = ReflectionTestUtils.getField(targetManager, "baseMapper");
        try {
            ReflectionTestUtils.setField(targetManager, "baseMapper", interceptingMapper);
            List<SessionRefreshTaskDO> leaseTasks = lease.tasks();
            String leaseToken = lease.token();
            assertThatThrownBy(() -> sessionRefreshTaskManager.markCompensationRequired(
                leaseTasks, leaseToken)).isInstanceOf(IllegalStateException.class)
                .hasMessage("会话刷新任务补偿阶段写入数量不一致");
        } finally {
            ReflectionTestUtils.setField(targetManager, "baseMapper", originalMapper);
        }
        List<Integer> stages = jdbcTemplate.queryForList(
            "SELECT revoke_required FROM sys_session_refresh_task WHERE id IN (?, ?) ORDER BY id",
            Integer.class, firstTaskId, secondTaskId);
        assertThat(stages).containsExactly(0, 0);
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

    private long connectionId(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("SELECT CONNECTION_ID()");
            ResultSet resultSet = statement.executeQuery()) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getLong(1);
        }
    }

    private Connection openRootConnection() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        String rawUrl = hikari.getJdbcUrl().replaceFirst("^jdbc:p6spy:", "jdbc:");
        return DriverManager.getConnection(rawUrl, "root", hikari.getPassword());
    }

    private static void lockTaskRowForUpdate(Connection connection, long taskId)
        throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
            "SELECT id FROM sys_session_refresh_task WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, taskId);
            try (ResultSet resultSet = statement.executeQuery()) {
                assertThat(resultSet.next()).isTrue();
            }
        }
    }

    private static void updateTask(Connection connection, String sql, Object value, long taskId)
        throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            if (value instanceof LocalDateTime dateTime) {
                statement.setObject(1, dateTime);
            } else {
                statement.setObject(1, value);
            }
            statement.setLong(2, taskId);
            assertThat(statement.executeUpdate()).isEqualTo(1);
        }
    }

    private void awaitRecordLockWaiters(Connection monitorConnection, long taskId,
        long blockingConnectionId, Future<?> future) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        String sql = "SELECT COUNT(DISTINCT w.REQUESTING_THREAD_ID) "
            + "FROM performance_schema.data_lock_waits AS w "
            + "JOIN performance_schema.data_locks AS bl "
            + "ON bl.ENGINE_LOCK_ID = w.BLOCKING_ENGINE_LOCK_ID "
            + "JOIN performance_schema.data_locks AS rl "
            + "ON rl.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID "
            + "JOIN performance_schema.threads AS bt ON bt.THREAD_ID = bl.THREAD_ID "
            + "WHERE bt.PROCESSLIST_ID = ? AND bl.OBJECT_SCHEMA = DATABASE() "
            + "AND bl.OBJECT_NAME = 'sys_session_refresh_task' "
            + "AND bl.LOCK_TYPE = 'RECORD' AND bl.INDEX_NAME = 'PRIMARY' "
            + "AND rl.OBJECT_SCHEMA = DATABASE() "
            + "AND rl.OBJECT_NAME = 'sys_session_refresh_task' "
            + "AND rl.LOCK_TYPE = 'RECORD'";
        try (PreparedStatement statement = monitorConnection.prepareStatement(sql)) {
            while (System.nanoTime() < deadline) {
                ensureStillWaiting(future);
                statement.setLong(1, blockingConnectionId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next() && resultSet.getInt(1) >= 1) {
                        return;
                    }
                }
                if (Thread.interrupted()) {
                    throw new InterruptedException("等待数据库行锁竞争被中断");
                }
                LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(10));
                if (Thread.interrupted()) {
                    throw new InterruptedException("等待数据库行锁竞争被中断");
                }
            }
        }
        throw new AssertionError("等待数据库行锁竞争超时: sys_session_refresh_task#" + taskId);
    }

    private void ensureStillWaiting(Future<?> future) throws Exception {
        if (!future.isDone()) {
            return;
        }
        future.get();
        throw new AssertionError("并发任务未进入锁等待即完成");
    }
}

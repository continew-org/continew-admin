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

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.hutool.json.JSONUtil;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.model.query.MessageQuery;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.model.resp.message.MessageResp;
import top.continew.admin.system.service.MessageService;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import javax.sql.DataSource;

/**
 * 消息与公告接收端数据边界集成测试（L2）
 *
 * <p>
 * 覆盖个人删除仅标记当前用户的 {@code sys_message_log.is_deleted}、不删除共享消息本体、
 * 不影响其他收件人，已读与删除在并发下保持幂等且不复活个人已删除记录，以及用户侧公告详情
 * 与已读写入要求已发布且当前用户为接收人。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class MessageNoticeBoundaryIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long USER_A = 901L;
    private static final Long USER_B = 902L;

    @Autowired
    private MessageService messageService;

    @Autowired
    private NoticeService noticeService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MessageMapper messageMapper;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private DataSource dataSource;

    private String probePrefix;
    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUp() {
        probePrefix = "qa_mnb_" + System.nanoTime();
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        TenantContextHolder.clear();
    }

    @AfterEach
    void cleanUp() {
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        TenantContextHolder.clear();
        String pattern = likePrefix(probePrefix);
        jdbcTemplate.update("DELETE FROM sys_message_log WHERE message_id IN "
            + "(SELECT id FROM sys_message WHERE title LIKE ? ESCAPE '!')", pattern);
        jdbcTemplate.update("DELETE FROM sys_message WHERE title LIKE ? ESCAPE '!'", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice_log WHERE notice_id IN "
            + "(SELECT id FROM sys_notice WHERE title LIKE ? ESCAPE '!')", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice WHERE title LIKE ? ESCAPE '!'", pattern);
        jdbcTemplate.update("DELETE FROM sys_message_log WHERE user_id IN (?, ?)", USER_A, USER_B);
        jdbcTemplate.update("DELETE FROM sys_notice_log WHERE user_id IN (?, ?)", USER_A, USER_B);
    }

    @Test
    void personalDeleteShouldNotAffectSharedMessageOrOtherRecipient() {
        String suffix = String.valueOf(System.nanoTime());
        long unreadBeforeA = unreadCount(USER_A);
        long unreadBeforeB = unreadCount(USER_B);
        long allMessageId =
            insertMessage(probePrefix + "_m_all_" + suffix, NoticeScopeEnum.ALL, null);
        long multiMessageId =
            insertMessage(probePrefix + "_m_multi_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_A), String.valueOf(USER_B)));
        long otherOnlyMessageId =
            insertMessage(probePrefix + "_m_other_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_B)));

        assertPreDeleteVisibility(allMessageId, multiMessageId, otherOnlyMessageId, unreadBeforeA);
        LocalDateTime aReadTime = markMultiReadAtFixedTime(multiMessageId, unreadBeforeA,
            unreadBeforeB);

        run(() -> messageService.delete(
            List.of(allMessageId, multiMessageId, otherOnlyMessageId), USER_A));
        assertPersonalDeletePersisted(allMessageId, multiMessageId, otherOnlyMessageId, aReadTime);
        // 重复删除保持幂等，不因无日志或已删除日志产生额外影响
        run(() -> messageService.delete(List.of(allMessageId, multiMessageId), USER_A));
        assertPersonalDeletePersisted(allMessageId, multiMessageId, otherOnlyMessageId, aReadTime);
        assertPersonalDeleteHiddenAndIdempotent(allMessageId, multiMessageId, otherOnlyMessageId,
            unreadBeforeA, unreadBeforeB, aReadTime);
        assertRecipientBUnaffected(allMessageId, multiMessageId, otherOnlyMessageId);
    }

    private void assertPreDeleteVisibility(long allMessageId, long multiMessageId,
        long otherOnlyMessageId, long unreadBeforeA) {
        assertThat(detail(allMessageId, USER_A)).isNotNull();
        assertThat(detail(multiMessageId, USER_A)).isNotNull();
        assertThat(detail(otherOnlyMessageId, USER_A)).isNull();
        assertThat(pageIds(USER_A)).contains(allMessageId, multiMessageId)
            .doesNotContain(otherOnlyMessageId);
        assertThat(unreadCount(USER_A)).isEqualTo(unreadBeforeA + 2);
    }

    private LocalDateTime markMultiReadAtFixedTime(long multiMessageId, long unreadBeforeA,
        long unreadBeforeB) {
        run(() -> messageService.readMessage(List.of(multiMessageId), USER_A));
        assertThat(logReadTime(multiMessageId, USER_A)).as("已读应写入读取时间").isNotNull();
        assertThat(logCount(multiMessageId, USER_B)).as("A 已读不得影响其他收件人日志").isZero();
        run(() -> messageService.readMessage(List.of(multiMessageId), USER_B));
        assertThat(logReadTime(multiMessageId, USER_B)).as("其他收件人已读应写入读取时间").isNotNull();
        LocalDateTime fixedReadTime = LocalDateTime.of(2020, 1, 1, 0, 0);
        jdbcTemplate.update(
            "UPDATE sys_message_log SET read_time = ? WHERE message_id = ? AND user_id = ?",
            fixedReadTime, multiMessageId, USER_A);
        LocalDateTime actualReadTime = logReadTime(multiMessageId, USER_A);
        assertThat(actualReadTime).isNotNull().isEqualTo(fixedReadTime);
        assertThat(unreadCount(USER_A)).isEqualTo(unreadBeforeA + 1);
        assertThat(unreadCount(USER_B)).isEqualTo(unreadBeforeB + 2);
        return actualReadTime;
    }

    private void assertPersonalDeletePersisted(long allMessageId, long multiMessageId,
        long otherOnlyMessageId, LocalDateTime aReadTime) {
        assertThat(messageRowExists(allMessageId)).as("个人删除不得删除共享消息本体").isTrue();
        assertThat(messageRowExists(multiMessageId)).isTrue();
        assertThat(messageRowExists(otherOnlyMessageId)).isTrue();
        assertThat(logDeleted(allMessageId, USER_A)).as("A 删除未读全员消息应写入个人删除状态").isTrue();
        assertThat(logReadTime(allMessageId, USER_A)).as("删除未读消息不应伪造已读时间").isNull();
        assertThat(logDeleted(multiMessageId, USER_A)).isTrue();
        assertThat(logReadTime(multiMessageId, USER_A)).as("删除已读消息应保留原已读时间")
            .isEqualTo(aReadTime);
        assertThat(logDeleted(multiMessageId, USER_B)).as("其他收件人的已读记录不得被清理").isFalse();
        assertThat(logHasReadTime(multiMessageId, USER_B)).isTrue();
        assertThat(logCount(otherOnlyMessageId, USER_A)).as("非收件人删除不得写入日志").isZero();
        assertThat(logCount(otherOnlyMessageId, USER_B)).isZero();
    }

    private void assertPersonalDeleteHiddenAndIdempotent(long allMessageId, long multiMessageId,
        long otherOnlyMessageId, long unreadBeforeA, long unreadBeforeB, LocalDateTime aReadTime) {
        assertThat(detail(allMessageId, USER_A)).isNull();
        assertThat(detail(multiMessageId, USER_A)).isNull();
        assertThat(detail(otherOnlyMessageId, USER_A)).isNull();
        assertThat(pageIds(USER_A)).doesNotContain(allMessageId, multiMessageId,
            otherOnlyMessageId);
        assertThat(unreadCount(USER_A)).isEqualTo(unreadBeforeA);
        assertThat(unreadCount(USER_B)).isEqualTo(unreadBeforeB + 2);

        // 已读与全部已读不得复活 A 的个人已删除记录，也不得改写已删除记录的读取时间
        run(() -> {
            messageService.readMessage(List.of(allMessageId, multiMessageId), USER_A);
            messageService.readMessage(null, USER_A);
        });
        assertThat(logDeleted(allMessageId, USER_A)).isTrue();
        assertThat(logDeleted(multiMessageId, USER_A)).isTrue();
        assertThat(logReadTime(allMessageId, USER_A)).isNull();
        assertThat(logReadTime(multiMessageId, USER_A)).isEqualTo(aReadTime);
        assertThat(logCount(otherOnlyMessageId, USER_A)).isZero();
    }

    private void assertRecipientBUnaffected(long allMessageId, long multiMessageId,
        long otherOnlyMessageId) {
        MessageDetailResp multiDetail = detail(multiMessageId, USER_B);
        assertThat(multiDetail).isNotNull();
        assertThat(multiDetail.getTitle()).startsWith(probePrefix);
        assertThat(pageIds(USER_B)).contains(allMessageId, multiMessageId, otherOnlyMessageId);
    }

    @Test
    void concurrentReadAndDeleteShouldNotResurrectPersonalDeletedMessage() throws Exception {
        for (int i = 0; i < 10; i++) {
            long messageId =
                insertMessage(probePrefix + "_m_race_" + i + "_" + System.nanoTime(),
                    NoticeScopeEnum.USER, List.of(String.valueOf(USER_A)));
            runConcurrentWhileRowLocked("sys_message",
                "SELECT id FROM sys_message WHERE id = ? FOR UPDATE", messageId,
                () -> messageService.readMessage(List.of(messageId), USER_A),
                () -> messageService.delete(List.of(messageId), USER_A));

            assertThat(logCount(messageId, USER_A)).isEqualTo(1);
            assertThat(logDeleted(messageId, USER_A)).as("并发已读与删除后最终必须保持删除状态")
                .isTrue();
            assertThat(detail(messageId, USER_A)).isNull();
            assertThat(messageRowExists(messageId)).isTrue();
        }
    }

    @Test
    void readAllCandidatesShouldFilterByCurrentTenant() {
        String suffix = Long.toString(System.nanoTime(), 36);
        long defaultTenantMessageId =
            insertMessage(probePrefix + "_t0_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_A)));
        long probeTenantMessageId =
            insertMessageForTenant(probePrefix + "_t1_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_A)), 999L);
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        List<Long> candidates = transactionTemplate.execute(status -> {
            messageMapper.dropReadCandidateTable();
            messageMapper.createReadCandidateTable();
            try {
                messageMapper.insertReadCandidates(USER_A, 999L);
                return messageMapper.selectReadCandidateIds(null, 100);
            } finally {
                messageMapper.dropReadCandidateTable();
            }
        });
        assertThat(candidates).contains(probeTenantMessageId)
            .doesNotContain(defaultTenantMessageId);
        TenantUtils.execute(999L, () -> messageService.readMessage(null, USER_A));
        assertThat(jdbcTemplate.queryForObject(
            "SELECT tenant_id FROM sys_message_log WHERE message_id = ? AND user_id = ?",
            Long.class, probeTenantMessageId, USER_A)).isEqualTo(999L);
        assertThat(logCount(defaultTenantMessageId, USER_A)).isZero();
    }

    @Test
    void candidateCursorShouldHandleNonPositiveIds() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        List<List<Long>> pages = transactionTemplate.execute(status -> {
            messageMapper.dropReadCandidateTable();
            messageMapper.createReadCandidateTable();
            try {
                jdbcTemplate.update(
                    "INSERT INTO tmp_message_read_candidates (id) VALUES (-1), (0), (1)");
                return List.of(messageMapper.selectReadCandidateIds(null, 2),
                    messageMapper.selectReadCandidateIds(0L, 2));
            } finally {
                messageMapper.dropReadCandidateTable();
            }
        });
        assertThat(pages.get(0)).containsExactly(-1L, 0L);
        assertThat(pages.get(1)).containsExactly(1L);
    }

    @Test
    void readAllShouldExcludeSmallerIdCommittedAfterSnapshot() throws Exception {
        String suffix = Long.toString(System.nanoTime(), 36);
        ExecutorService pool = Executors.newSingleThreadExecutor();
        long delayedId;
        long candidateId;
        try (Connection lockConnection = openRootConnection();
            Connection monitorConnection = openRootConnection()) {
            lockConnection.setAutoCommit(false);
            long blockingConnectionId = connectionId(lockConnection);
            delayedId = insertUncommittedMessage(lockConnection,
                probePrefix + "_d_" + suffix, List.of(String.valueOf(USER_A)));
            candidateId = insertMessage(probePrefix + "_s_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_A)));
            assertThat(delayedId).isLessThan(candidateId);
            try (PreparedStatement statement = lockConnection
                .prepareStatement("SELECT id FROM sys_message WHERE id = ? FOR UPDATE")) {
                statement.setLong(1, candidateId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                }
            }
            Future<?> readAllFuture =
                pool.submit(() -> run(() -> messageService.readMessage(null, USER_A)));
            awaitRecordLockWaiters(monitorConnection, "sys_message", candidateId,
                blockingConnectionId, 1, readAllFuture);
            lockConnection.commit();
            readAllFuture.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(logHasReadTime(candidateId, USER_A)).as("已提交候选消息应写入已读记录").isTrue();
        assertThat(logCount(delayedId, USER_A))
            .as("较小 ID 在快照后延迟提交不得纳入全部已读 delayed=%s candidate=%s",
                delayedId, candidateId)
            .isZero();
        assertThat(detail(delayedId, USER_A)).as("延迟提交消息仍应可见且保持未读").isNotNull();
    }

    @Test
    void noticeUserReadShouldRequirePublishedNoticeAndRecipient() {
        String suffix = String.valueOf(System.nanoTime());
        long draftId = insertNotice(probePrefix + "_n_draft_" + suffix, NoticeStatusEnum.DRAFT,
            NoticeScopeEnum.ALL, null);
        long pendingId =
            insertNotice(probePrefix + "_n_pending_" + suffix, NoticeStatusEnum.PENDING,
                NoticeScopeEnum.ALL, null);
        long allNoticeId =
            insertNotice(probePrefix + "_n_all_" + suffix, NoticeStatusEnum.PUBLISHED,
                NoticeScopeEnum.ALL, null);
        long userNoticeId =
            insertNotice(probePrefix + "_n_user_" + suffix, NoticeStatusEnum.PUBLISHED,
                NoticeScopeEnum.USER, List.of(String.valueOf(USER_B)));

        assertThat(runResult(() -> noticeService.getForUser(draftId, USER_A))).isNull();
        assertThat(runResult(() -> noticeService.getForUser(pendingId, USER_A))).isNull();
        assertThat(runResult(() -> noticeService.getForUser(userNoticeId, USER_A))).isNull();
        run(() -> {
            noticeService.readNotice(draftId, USER_A);
            noticeService.readNotice(pendingId, USER_A);
            noticeService.readNotice(userNoticeId, USER_A);
        });
        assertThat(noticeLogCount(draftId, USER_A)).isZero();
        assertThat(noticeLogCount(pendingId, USER_A)).isZero();
        assertThat(noticeLogCount(userNoticeId, USER_A)).isZero();

        assertThat(runResult(() -> noticeService.getForUser(allNoticeId, USER_A))).isNotNull();
        assertThat(runResult(() -> noticeService.getForUser(userNoticeId, USER_B))).isNotNull();
        run(() -> {
            noticeService.readNotice(allNoticeId, USER_A);
            noticeService.readNotice(allNoticeId, USER_A);
            noticeService.readNotice(userNoticeId, USER_B);
        });
        assertThat(noticeLogCount(allNoticeId, USER_A)).isEqualTo(1);
        assertThat(noticeLogCount(userNoticeId, USER_B)).isEqualTo(1);
        assertThat(noticeLogCount(userNoticeId, USER_A)).isZero();

        List<Long> unreadIdsA = runResult(() -> noticeService.listUnreadIdsByUserId(null, USER_A));
        Assertions.assertFalse(
            unreadIdsA.contains(draftId) || unreadIdsA.contains(pendingId)
                || unreadIdsA.contains(userNoticeId) || unreadIdsA.contains(allNoticeId),
            "草稿、待发布及非接收人公告不应出现在未读列表");
        List<Long> unreadIdsB = runResult(() -> noticeService.listUnreadIdsByUserId(null, USER_B));
        assertThat(unreadIdsB).contains(allNoticeId)
            .doesNotContain(draftId, pendingId, userNoticeId);
    }

    @Test
    void concurrentNoticeReadShouldKeepSingleLog() throws Exception {
        long noticeId = insertNotice(probePrefix + "_n_race_" + System.nanoTime(),
            NoticeStatusEnum.PUBLISHED, NoticeScopeEnum.ALL, null);
        runConcurrentWhileRowLocked("sys_notice",
            "SELECT id FROM sys_notice WHERE id = ? FOR UPDATE", noticeId,
            () -> noticeService.readNotice(noticeId, USER_A),
            () -> noticeService.readNotice(noticeId, USER_A));

        assertThat(noticeLogCount(noticeId, USER_A)).isEqualTo(1);
    }

    private long insertUncommittedMessage(Connection connection, String title,
        List<String> users) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement(
            "INSERT INTO sys_message (title, content, type, path, scope, users, create_time, "
                + "deleted, tenant_id) VALUES (?, 'probe content', 1, NULL, ?, ?, NOW(), 0, ?)",
            java.sql.Statement.RETURN_GENERATED_KEYS)) {
            statement.setString(1, title);
            statement.setInt(2, NoticeScopeEnum.USER.getValue());
            statement.setString(3, JSONUtil.toJsonStr(users));
            statement.setLong(4, DEFAULT_TENANT_ID);
            statement.executeUpdate();
            try (ResultSet generatedKeys = statement.getGeneratedKeys()) {
                assertThat(generatedKeys.next()).isTrue();
                return generatedKeys.getLong(1);
            }
        }
    }

    private long insertMessage(String title, NoticeScopeEnum scope, List<String> users) {
        return insertMessageForTenant(title, scope, users, DEFAULT_TENANT_ID);
    }

    private long insertMessageForTenant(String title, NoticeScopeEnum scope, List<String> users,
        Long tenantId) {
        jdbcTemplate.update(
            "INSERT INTO sys_message (title, content, type, path, scope, users, create_time, "
                + "deleted, tenant_id) VALUES (?, ?, 1, NULL, ?, ?, NOW(), 0, ?)",
            title, "probe content", scope.getValue(),
            users == null ? null : JSONUtil.toJsonStr(users), tenantId);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_message WHERE title = ?", Long.class,
            title);
    }

    private long insertNotice(String title, NoticeStatusEnum status, NoticeScopeEnum scope,
        List<String> users) {
        LocalDateTime publishTime = NoticeStatusEnum.PENDING.equals(status)
            ? LocalDateTime.now().plusDays(1)
            : LocalDateTime.now();
        jdbcTemplate.update(
            "INSERT INTO sys_notice (title, content, type, notice_scope, notice_users, "
                + "notice_methods, is_timing, publish_time, is_top, status, create_user, "
                + "create_time, deleted, tenant_id) "
                + "VALUES (?, ?, '1', ?, ?, '[2]', b'0', ?, b'0', ?, 1, NOW(), 0, ?)",
            title, "probe notice", scope.getValue(),
            users == null ? null : JSONUtil.toJsonStr(users), publishTime, status.getValue(),
            DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_notice WHERE title = ?", Long.class,
            title);
    }

    private void runConcurrentWhileRowLocked(String table, String lockSql, long id,
        Runnable firstAction, Runnable secondAction) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (Connection lockConnection = openRootConnection();
            Connection monitorConnection = openRootConnection()) {
            lockConnection.setAutoCommit(false);
            long blockingConnectionId = connectionId(lockConnection);
            try (PreparedStatement statement = lockConnection.prepareStatement(lockSql)) {
                statement.setLong(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    assertThat(resultSet.next()).isTrue();
                }
            }
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<?> firstFuture = pool.submit(() -> runRace(ready, start, firstAction));
            Future<?> secondFuture = pool.submit(() -> runRace(ready, start, secondAction));
            Throwable failure = null;
            try {
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                start.countDown();
                awaitRecordLockWaiters(monitorConnection, table, id, blockingConnectionId, 2,
                    firstFuture, secondFuture);
            } catch (Throwable t) {
                failure = t;
            } finally {
                try {
                    lockConnection.commit();
                } catch (Throwable t) {
                    failure = appendFailure(failure, t);
                }
                failure = awaitFuture(firstFuture, failure);
                failure = awaitFuture(secondFuture, failure);
                pool.shutdownNow();
            }
            if (failure != null) {
                if (failure instanceof Exception exception) {
                    throw exception;
                }
                if (failure instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException(failure);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    private long connectionId(Connection connection) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("SELECT CONNECTION_ID()");
            ResultSet resultSet = statement.executeQuery()) {
            assertThat(resultSet.next()).isTrue();
            return resultSet.getLong(1);
        }
    }

    private Throwable appendFailure(Throwable failure, Throwable next) {
        if (failure == null) {
            return next;
        }
        failure.addSuppressed(next);
        return failure;
    }

    private Throwable awaitFuture(Future<?> future, Throwable failure) {
        try {
            future.get(10, TimeUnit.SECONDS);
            return failure;
        } catch (ExecutionException e) {
            return appendFailure(failure, e.getCause());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return appendFailure(failure, e);
        } catch (Throwable t) {
            return appendFailure(failure, t);
        }
    }

    private Connection openRootConnection() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        String rawUrl = hikari.getJdbcUrl().replaceFirst("^jdbc:p6spy:", "jdbc:");
        return java.sql.DriverManager.getConnection(rawUrl, "root", hikari.getPassword());
    }

    private void awaitRecordLockWaiters(Connection monitorConnection, String table, long id,
        long blockingConnectionId, int expected, Future<?>... futures) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        String sql = "SELECT COUNT(DISTINCT w.REQUESTING_THREAD_ID) "
            + "FROM performance_schema.data_lock_waits AS w "
            + "JOIN performance_schema.data_locks AS bl "
            + "ON bl.ENGINE_LOCK_ID = w.BLOCKING_ENGINE_LOCK_ID "
            + "JOIN performance_schema.data_locks AS rl "
            + "ON rl.ENGINE_LOCK_ID = w.REQUESTING_ENGINE_LOCK_ID "
            + "JOIN performance_schema.threads AS bt ON bt.THREAD_ID = bl.THREAD_ID "
            + "WHERE bt.PROCESSLIST_ID = ? AND bl.OBJECT_SCHEMA = DATABASE() "
            + "AND bl.OBJECT_NAME = ? AND bl.LOCK_TYPE = 'RECORD' "
            + "AND bl.INDEX_NAME = 'PRIMARY' AND rl.OBJECT_SCHEMA = DATABASE() "
            + "AND rl.OBJECT_NAME = ? AND rl.LOCK_TYPE = 'RECORD'";
        try (PreparedStatement statement = monitorConnection.prepareStatement(sql)) {
            while (System.nanoTime() < deadline) {
                for (Future<?> future : futures) {
                    ensureStillWaiting(future);
                }
                statement.setLong(1, blockingConnectionId);
                statement.setString(2, table);
                statement.setString(3, table);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (resultSet.next() && resultSet.getInt(1) >= expected) {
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
        throw new AssertionError("等待数据库行锁竞争超时: " + table + "#" + id);
    }

    private void ensureStillWaiting(Future<?> future) throws Exception {
        if (!future.isDone()) {
            return;
        }
        future.get();
        throw new AssertionError("并发任务未进入锁等待即完成");
    }

    private void run(Runnable action) {
        TenantUtils.execute(DEFAULT_TENANT_ID, action);
    }

    private <T> T runResult(java.util.function.Supplier<T> supplier) {
        AtomicReference<T> result = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> result.set(supplier.get()));
        return result.get();
    }

    private void runRace(CountDownLatch ready, CountDownLatch start, Runnable action) {
        SaTokenContextMockUtil.setMockContext();
        try {
            ready.countDown();
            if (!start.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("并发用例启动栅栏超时");
            }
            TenantUtils.execute(DEFAULT_TENANT_ID, action);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("并发用例被中断", e);
        } finally {
            SaTokenContextMockUtil.clearContext();
            TenantContextHolder.clear();
        }
    }

    private long unreadCount(Long userId) {
        return runResult(() -> messageService.countUnreadByUserId(userId, false).getTotal());
    }

    private MessageDetailResp detail(long messageId, Long userId) {
        return runResult(() -> messageService.get(messageId, userId));
    }

    private List<Long> pageIds(Long userId) {
        return runResult(() -> {
            MessageQuery query = new MessageQuery();
            query.setUserId(userId);
            query.setTitle(probePrefix);
            PageQuery pageQuery = new PageQuery();
            pageQuery.setPage(1);
            pageQuery.setSize(100);
            return messageService.page(query, pageQuery)
                .getList()
                .stream()
                .map(MessageResp::getId)
                .toList();
        });
    }

    private boolean messageRowExists(long messageId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message WHERE id = ? AND deleted = 0", Long.class,
            messageId) == 1L;
    }

    private long logCount(long messageId, Long userId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = ? AND user_id = ?",
            Long.class, messageId, userId);
    }

    private boolean logDeleted(long messageId, Long userId) {
        Integer value = jdbcTemplate.queryForObject(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = ? AND user_id = ?",
            Integer.class, messageId, userId);
        return value != null && value == 1;
    }

    private LocalDateTime logReadTime(long messageId, Long userId) {
        List<LocalDateTime> readTimes = jdbcTemplate.query(
            "SELECT read_time FROM sys_message_log WHERE message_id = ? AND user_id = ?",
            (rs, rowNum) -> rs.getObject("read_time", LocalDateTime.class), messageId, userId);
        return readTimes.isEmpty() ? null : readTimes.get(0);
    }

    private boolean logHasReadTime(long messageId, Long userId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = ? AND user_id = ? "
                + "AND read_time IS NOT NULL",
            Long.class, messageId, userId) == 1L;
    }

    private long noticeLogCount(long noticeId, Long userId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notice_log WHERE notice_id = ? AND user_id = ?", Long.class,
            noticeId, userId);
    }

    private String likePrefix(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }
}

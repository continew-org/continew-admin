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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.model.query.MessageQuery;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.service.MessageService;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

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
    }

    @Test
    void personalDeleteShouldNotAffectSharedMessageOrOtherRecipient() {
        String suffix = String.valueOf(System.nanoTime());
        final long unreadBeforeA = unreadCount(USER_A);
        final long unreadBeforeB = unreadCount(USER_B);
        long allMessageId =
            insertMessage(probePrefix + "_m_all_" + suffix, NoticeScopeEnum.ALL, null);
        long multiMessageId =
            insertMessage(probePrefix + "_m_multi_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_A), String.valueOf(USER_B)));
        long otherOnlyMessageId =
            insertMessage(probePrefix + "_m_other_" + suffix, NoticeScopeEnum.USER,
                List.of(String.valueOf(USER_B)));

        run(() -> messageService.readMessage(List.of(multiMessageId), USER_B));
        run(() -> messageService.delete(
            List.of(allMessageId, multiMessageId, otherOnlyMessageId), USER_A));
        // 重复删除保持幂等，不因无日志或已删除日志产生额外影响
        run(() -> messageService.delete(List.of(allMessageId, multiMessageId), USER_A));

        assertThat(messageRowExists(allMessageId)).as("个人删除不得删除共享消息本体").isTrue();
        assertThat(messageRowExists(multiMessageId)).isTrue();
        assertThat(messageRowExists(otherOnlyMessageId)).isTrue();
        assertThat(logDeleted(allMessageId, USER_A)).as("A 删除未读全员消息应写入个人删除状态").isTrue();
        assertThat(logHasReadTime(allMessageId, USER_A)).as("删除未读消息不应伪造已读时间").isFalse();
        assertThat(logDeleted(multiMessageId, USER_A)).isTrue();
        assertThat(logDeleted(multiMessageId, USER_B)).as("其他收件人的已读记录不得被清理").isFalse();
        assertThat(logHasReadTime(multiMessageId, USER_B)).isTrue();
        assertThat(logCount(otherOnlyMessageId, USER_A)).as("非收件人删除不得写入日志").isZero();
        assertThat(logCount(otherOnlyMessageId, USER_B)).isZero();

        assertThat(detail(allMessageId, USER_A)).isNull();
        assertThat(detail(multiMessageId, USER_A)).isNull();
        assertThat(detail(otherOnlyMessageId, USER_A)).isNull();
        assertThat(pageIds(USER_A)).doesNotContain(allMessageId, multiMessageId,
            otherOnlyMessageId);
        assertThat(unreadCount(USER_A)).isEqualTo(unreadBeforeA);
        assertThat(unreadCount(USER_B)).isEqualTo(unreadBeforeB + 2);

        // 已读与全部已读不得复活 A 的个人已删除记录
        run(() -> {
            messageService.readMessage(List.of(allMessageId, multiMessageId), USER_A);
            messageService.readMessage(null, USER_A);
        });
        assertThat(logDeleted(allMessageId, USER_A)).isTrue();
        assertThat(logDeleted(multiMessageId, USER_A)).isTrue();
        assertThat(logCount(otherOnlyMessageId, USER_A)).isZero();

        // B 侧数据保持可读，共享消息本体未被个人删除影响
        MessageDetailResp multiDetail = detail(multiMessageId, USER_B);
        assertThat(multiDetail).isNotNull();
        assertThat(multiDetail.getTitle()).startsWith(probePrefix);
        assertThat(pageIds(USER_B)).contains(allMessageId, multiMessageId, otherOnlyMessageId);
    }

    @Test
    void concurrentReadAndDeleteShouldNotResurrectPersonalDeletedMessage() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int i = 0; i < 10; i++) {
                long messageId =
                    insertMessage(probePrefix + "_m_race_" + i + "_" + System.nanoTime(),
                        NoticeScopeEnum.USER, List.of(String.valueOf(USER_A)));
                CountDownLatch ready = new CountDownLatch(2);
                CountDownLatch start = new CountDownLatch(1);
                Future<?> readFuture = pool.submit(() -> runRace(ready, start,
                    () -> messageService.readMessage(List.of(messageId), USER_A)));
                Future<?> deleteFuture = pool.submit(() -> runRace(ready, start,
                    () -> messageService.delete(List.of(messageId), USER_A)));
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
                start.countDown();
                readFuture.get(10, TimeUnit.SECONDS);
                deleteFuture.get(10, TimeUnit.SECONDS);

                assertThat(logCount(messageId, USER_A)).isEqualTo(1);
                assertThat(logDeleted(messageId, USER_A)).as("并发已读与删除后最终必须保持删除状态")
                    .isTrue();
                assertThat(detail(messageId, USER_A)).isNull();
                assertThat(messageRowExists(messageId)).isTrue();
            }
        } finally {
            pool.shutdownNow();
        }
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
        assertThat(unreadIdsA).doesNotContain(draftId, pendingId, userNoticeId, allNoticeId);
        List<Long> unreadIdsB = runResult(() -> noticeService.listUnreadIdsByUserId(null, USER_B));
        assertThat(unreadIdsB).contains(allNoticeId)
            .doesNotContain(draftId, pendingId, userNoticeId);
    }

    @Test
    void concurrentNoticeReadShouldKeepSingleLog() throws Exception {
        long noticeId = insertNotice(probePrefix + "_n_race_" + System.nanoTime(),
            NoticeStatusEnum.PUBLISHED, NoticeScopeEnum.ALL, null);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            Future<?> firstFuture = pool.submit(() -> runRace(ready, start,
                () -> noticeService.readNotice(noticeId, USER_A)));
            Future<?> secondFuture = pool.submit(() -> runRace(ready, start,
                () -> noticeService.readNotice(noticeId, USER_A)));
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            firstFuture.get(10, TimeUnit.SECONDS);
            secondFuture.get(10, TimeUnit.SECONDS);
        } finally {
            pool.shutdownNow();
        }
        assertThat(noticeLogCount(noticeId, USER_A)).isEqualTo(1);
    }

    private long insertMessage(String title, NoticeScopeEnum scope, List<String> users) {
        jdbcTemplate.update(
            "INSERT INTO sys_message (title, content, type, path, scope, users, create_time, "
                + "deleted, tenant_id) VALUES (?, ?, 1, NULL, ?, ?, NOW(), 0, ?)",
            title, "probe content", scope.getValue(),
            users == null ? null : JSONUtil.toJsonStr(users), DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_message WHERE title = ?", Long.class,
            title);
    }

    private long insertNotice(String title, NoticeStatusEnum status, NoticeScopeEnum scope,
        List<String> users) {
        jdbcTemplate.update(
            "INSERT INTO sys_notice (title, content, type, notice_scope, notice_users, "
                + "notice_methods, is_timing, publish_time, is_top, status, create_user, "
                + "create_time, deleted, tenant_id) "
                + "VALUES (?, ?, '1', ?, ?, '[2]', b'0', NOW(), b'0', ?, 1, NOW(), 0, ?)",
            title, "probe notice", scope.getValue(),
            users == null ? null : JSONUtil.toJsonStr(users), status.getValue(),
            DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_notice WHERE title = ?", Long.class,
            title);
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
                .map(item -> item.getId())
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

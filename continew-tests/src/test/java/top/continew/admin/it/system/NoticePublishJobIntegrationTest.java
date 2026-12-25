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
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;

import cn.hutool.json.JSONUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.job.NoticePublishJob;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.model.req.NoticeReq;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.messaging.websocket.util.WebSocketUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公告发布任务集成测试（L2）
 *
 * <p>
 * 覆盖按公告所属租户切换上下文发布、事务提交后才推送、任意公告发布失败整批回滚且不推送、
 * 仅弹窗公告仍需通过接收人校验等真实数据库与事务语义；所属租户缺失跳过的分支由单元测试
 * 覆盖，数据库列 tenant_id 非空无法构造该状态。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class NoticePublishJobIntegrationTest extends BaseIntegrationTest {

    private static final Long TENANT_A = 992101L;
    private static final Long TENANT_B = 992102L;

    @Autowired
    private NoticePublishJob.Scheduler scheduler;

    @Autowired
    private NoticeService noticeService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final String probePrefix = "qa_notice_job_" + System.nanoTime();

    @BeforeEach
    void cleanBefore() {
        cleanProbeData();
    }

    @AfterEach
    void cleanAfter() {
        cleanProbeData();
    }

    @Test
    void shouldPublishMultipleTenantsAndPushOnlyAfterCommit() {
        String titleA = probePrefix + "_a";
        String titleB = probePrefix + "_b";
        long noticeA = insertNotice(titleA, NoticeStatusEnum.PENDING, NoticeScopeEnum.ALL, null,
            List.of(NoticeMethodEnum.SYSTEM_MESSAGE), TENANT_A);
        long noticeB = insertNotice(titleB, NoticeStatusEnum.PENDING, NoticeScopeEnum.ALL, null,
            List.of(NoticeMethodEnum.SYSTEM_MESSAGE), TENANT_B);
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            transactionTemplate.executeWithoutResult(status -> {
                scheduler.publishNoticeWithSchedule();
                webSocketMock.verifyNoInteractions();
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(2));
        }

        assertThat(noticeStatus(noticeA)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
        assertThat(noticeStatus(noticeB)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
        assertThat(messageCount(titleA)).isEqualTo(1L);
        assertThat(messageCount(titleB)).isEqualTo(1L);
        assertThat(messageTenantId(titleA)).isEqualTo(TENANT_A);
        assertThat(messageTenantId(titleB)).isEqualTo(TENANT_B);
    }

    @Test
    void shouldRollbackWholeBatchWithoutPushWhenOneNoticeFails() {
        String validTitle = probePrefix + "_valid";
        String invalidTitle = probePrefix + "_invalid";
        long validNotice = insertNotice(validTitle, NoticeStatusEnum.PENDING, NoticeScopeEnum.ALL,
            null, List.of(NoticeMethodEnum.SYSTEM_MESSAGE), TENANT_A);
        long invalidNotice = insertNotice(invalidTitle, NoticeStatusEnum.PENDING,
            NoticeScopeEnum.USER, List.of("not-a-number"),
            List.of(NoticeMethodEnum.SYSTEM_MESSAGE), TENANT_B);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            assertThatThrownBy(scheduler::publishNoticeWithSchedule)
                .isInstanceOf(BadRequestException.class);
            webSocketMock.verifyNoInteractions();
        }

        assertThat(noticeStatus(validNotice)).isEqualTo(NoticeStatusEnum.PENDING.getValue());
        assertThat(noticeStatus(invalidNotice)).isEqualTo(NoticeStatusEnum.PENDING.getValue());
        assertThat(messageCount(validTitle)).isZero();
        assertThat(messageCount(invalidTitle)).isZero();
    }

    @Test
    void shouldPublishPopupOnlyThroughUnifiedValidationWithoutMessageOrPush() {
        String title = probePrefix + "_popup_only";
        long noticeId = insertNotice(title, NoticeStatusEnum.PENDING, NoticeScopeEnum.ALL, null,
            List.of(NoticeMethodEnum.POPUP), TENANT_A);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            scheduler.publishNoticeWithSchedule();
            webSocketMock.verifyNoInteractions();
        }

        assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
        assertThat(messageCount(title)).isZero();
    }

    @Test
    void shouldRejectPopupOnlyNoticeWithInvalidRecipientsInsteadOfPublishing() {
        String title = probePrefix + "_popup_invalid";
        long noticeId = insertNotice(title, NoticeStatusEnum.PENDING, NoticeScopeEnum.USER,
            List.of("not-a-number"), List.of(NoticeMethodEnum.POPUP), TENANT_A);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            assertThatThrownBy(scheduler::publishNoticeWithSchedule)
                .isInstanceOf(BadRequestException.class);
            webSocketMock.verifyNoInteractions();
        }

        assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PENDING.getValue());
        assertThat(messageCount(title)).isZero();
    }

    @Test
    void shouldPublishPendingNoticeNormalizedToAllScopeByServiceUpdate() {
        String oldTitle = probePrefix + "_update_pending_all_old";
        String title = probePrefix + "_update_pending_all";
        long noticeId = insertNotice(oldTitle, NoticeStatusEnum.DRAFT, NoticeScopeEnum.USER,
            List.of("1"), List.of(NoticeMethodEnum.SYSTEM_MESSAGE), TENANT_A);
        NoticeReq req = new NoticeReq();
        req.setTitle(title);
        req.setContent("probe notice");
        req.setType("1");
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeUsers(null);
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setIsTiming(true);
        req.setPublishTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).minusMinutes(1));
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        PlatformTranslationFixture.run(TENANT_A, "system:notice:update",
            () -> noticeService.update(req, noticeId));

        assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PENDING.getValue());
        assertThat(noticeUsersJson(noticeId)).isEqualTo("[]");
        assertThat(messageCount(oldTitle)).isZero();

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            scheduler.publishNoticeWithSchedule();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(1));
        }

        assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
        assertThat(noticeUsersJson(noticeId)).isEqualTo("[]");
        assertThat(messageCount(title)).isEqualTo(1L);
    }

    private long insertNotice(String title, NoticeStatusEnum status, NoticeScopeEnum scope,
        List<String> users, List<NoticeMethodEnum> methods, Long tenantId) {
        jdbcTemplate.update("INSERT INTO sys_notice (title, content, type, notice_scope, "
            + "notice_users, notice_methods, is_timing, publish_time, is_top, status, "
            + "create_user, create_time, deleted, tenant_id) VALUES (?, 'probe notice', '1', ?, ?, "
            + "?, b'0', DATE_SUB(NOW(), INTERVAL 1 MINUTE), b'0', ?, 1, NOW(), 0, ?)", title,
            scope.getValue(), users == null ? null : JSONUtil.toJsonStr(users),
            JSONUtil.toJsonStr(methods.stream().map(NoticeMethodEnum::getValue).toList()),
            status.getValue(), tenantId);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_notice WHERE title = ?", Long.class,
            title);
    }

    private int noticeStatus(long noticeId) {
        Integer status = jdbcTemplate.queryForObject(
            "SELECT status FROM sys_notice WHERE id = ?", Integer.class, noticeId);
        return status == null ? -1 : status;
    }

    private String noticeUsersJson(long noticeId) {
        return jdbcTemplate.queryForObject("SELECT notice_users FROM sys_notice WHERE id = ?",
            String.class, noticeId);
    }

    private long messageCount(String noticeTitle) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message WHERE content LIKE CONCAT('%', ?, '%')", Long.class,
            noticeTitle);
    }

    private Long messageTenantId(String noticeTitle) {
        return jdbcTemplate.queryForObject(
            "SELECT tenant_id FROM sys_message WHERE content LIKE CONCAT('%', ?, '%') LIMIT 1",
            Long.class, noticeTitle);
    }

    private void cleanProbeData() {
        String pattern = probePrefix + "%";
        jdbcTemplate.update("DELETE FROM sys_message_log WHERE message_id IN "
            + "(SELECT id FROM sys_message WHERE content LIKE ?)", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice_log WHERE notice_id IN "
            + "(SELECT id FROM sys_notice WHERE title LIKE ?)", pattern);
        jdbcTemplate.update("DELETE FROM sys_message WHERE content LIKE ?", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice WHERE title LIKE ?", pattern);
    }
}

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.core.bean.BeanUtil;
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
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.model.query.NoticeQuery;
import top.continew.admin.system.model.req.NoticeReq;
import top.continew.admin.system.model.resp.notice.NoticeDetailResp;
import top.continew.admin.system.model.resp.notice.NoticeResp;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.BasePageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;
import top.continew.starter.messaging.websocket.util.WebSocketUtils;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * 公告租户边界与接收用户校验集成测试（L2）
 *
 * <p>
 * 覆盖指定用户范围公告的接收用户整批校验（无效、已删除、跨租户、非数字、空列表）、全员
 * 范围不允许携带接收用户、跨租户公告不可见/不可改/不可删/不可发布、批量删除包含他租户
 * 公告时整批拒绝，以及拒绝路径不写入公告/消息/消息日志且不触发 WebSocket 推送。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class NoticeTenantBoundaryIntegrationTest extends BaseIntegrationTest {

    private static final Long TENANT_A = 992001L;
    private static final Long TENANT_B = 992002L;
    private static final List<Integer> SYSTEM_MESSAGE_METHOD =
        List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue());

    @Autowired
    private NoticeService noticeService;

    @Autowired
    private NoticeMapper noticeMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final String probeToken = Long.toString(System.nanoTime(), 36);
    private final String probePrefix = "qa_notice_boundary_" + probeToken;
    private Long userA;
    private Long deletedUserA;
    private Long userB;

    @BeforeEach
    void setUp() {
        cleanProbeData();
        userA = insertUser(TENANT_A, "a");
        deletedUserA = insertUser(TENANT_A, "deleted");
        jdbcTemplate.update("UPDATE sys_user SET deleted = id WHERE id = ?", deletedUserA);
        userB = insertUser(TENANT_B, "b");
    }

    @AfterEach
    void cleanUp() {
        cleanProbeData();
    }

    @Test
    void createShouldRejectInvalidUserRecipientsAsWholeBatchWithoutSideEffects() {
        long noticesBefore = countProbeNotices();
        long messagesBefore = countProbeMessages();
        long messageLogsBefore = countProbeMessageLogs();
        List<List<String>> invalidRecipients = List.of(List.of(), List.of("not-a-number"),
            List.of(String.valueOf(userA), String.valueOf(deletedUserA)),
            List.of(String.valueOf(userA), String.valueOf(userB)),
            List.of(String.valueOf(userA), "999999999"),
            Arrays.asList(String.valueOf(userA), null));

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            for (int i = 0; i < invalidRecipients.size(); i++) {
                String title = probePrefix + "_invalid_" + i;
                NoticeReq req = buildReq(title, NoticeScopeEnum.USER, invalidRecipients.get(i),
                    NoticeStatusEnum.DRAFT);
                BadRequestException exception = assertThrows(
                    BadRequestException.class, () -> runAs(TENANT_A, "system:notice:create",
                        () -> noticeService.create(req)));
                assertThat(exception.getMessage()).contains("公告通知用户包含无效");
            }
            assertThat(countProbeNotices()).as("非法接收用户不得写入公告").isEqualTo(noticesBefore);
            assertThat(countProbeMessages()).as("非法接收用户不得写入消息")
                .isEqualTo(messagesBefore);
            assertThat(countProbeMessageLogs()).as("非法接收用户不得写入消息日志")
                .isEqualTo(messageLogsBefore);
            webSocketMock.verifyNoInteractions();

            String validTitle = probePrefix + "_valid_user";
            Long noticeId = createNotice(TENANT_A, validTitle, NoticeScopeEnum.USER, List
                .of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);
            assertThat(noticeId).isNotNull();
            assertThat(noticeTenantId(noticeId)).isEqualTo(TENANT_A);
            assertThat(countProbeNecessaryMessages(validTitle)).isZero();

            NoticeReq invalidUpdate = buildReq(probePrefix + "_updated", NoticeScopeEnum.USER,
                List.of(String.valueOf(userA), String.valueOf(userB)), NoticeStatusEnum.DRAFT);
            BadRequestException updateException = assertThrows(
                BadRequestException.class, () -> runAsVoid(TENANT_A, "system:notice:update",
                    () -> noticeService.update(invalidUpdate, noticeId)));
            assertThat(updateException.getMessage()).contains("公告通知用户包含无效");
            assertThat(noticeTitle(noticeId)).as("整批拒绝后原标题不得被修改").isEqualTo(validTitle);
            assertThat(countProbeNecessaryMessages(validTitle)).isZero();

            NoticeReq invalidPublishUpdate = buildReq(probePrefix + "_publish_invalid",
                NoticeScopeEnum.USER, List.of(String.valueOf(userA), String.valueOf(userB)),
                NoticeStatusEnum.PUBLISHED);
            BadRequestException publishUpdateException =
                assertThrows(BadRequestException.class,
                    () -> runAsVoid(TENANT_A, "system:notice:update",
                        () -> noticeService.update(invalidPublishUpdate, noticeId)));
            assertThat(publishUpdateException.getMessage()).contains("公告通知用户包含无效");
            assertThat(noticeStatus(noticeId)).as("拒绝后公告仍应为草稿")
                .isEqualTo(NoticeStatusEnum.DRAFT.getValue());
            assertThat(countProbeNecessaryMessages(validTitle)).isZero();
            webSocketMock.verifyNoInteractions();
        }
    }

    @Test
    void allScopeShouldRejectNoticeUsersAndAllowEmptyRecipients() {
        long noticesBefore = countProbeNotices();
        long messagesBefore = countProbeMessages();
        String invalidTitle = probePrefix + "_all_with_users";
        NoticeReq invalidReq = buildReq(invalidTitle, NoticeScopeEnum.ALL, List
            .of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            BadRequestException exception = assertThrows(
                BadRequestException.class, () -> runAs(TENANT_A, "system:notice:create",
                    () -> noticeService.create(invalidReq)));
            assertThat(exception.getMessage()).contains("选择全部用户时不允许指定通知用户");
            assertThat(countProbeNotices()).as("全员公告携带接收用户不得写入").isEqualTo(noticesBefore);
            assertThat(countProbeMessages()).isEqualTo(messagesBefore);
            webSocketMock.verifyNoInteractions();

            Long validId = createNotice(TENANT_A, probePrefix + "_all_valid", NoticeScopeEnum.ALL,
                null, NoticeStatusEnum.DRAFT);
            assertThat(validId).isNotNull();
            assertThat(noticeTenantId(validId)).isEqualTo(TENANT_A);
            assertThat(noticeUsersJson(validId)).isEqualTo("[]");
        }
    }

    @Test
    void publishShouldRejectInvalidRecipientsAndCrossTenantNoticeWithoutPush() {
        String titleA = probePrefix + "_publish_reject";
        Long noticeId = createNotice(TENANT_A, titleA, NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        jdbcTemplate.update("UPDATE sys_notice SET notice_users = NULL WHERE id = ?", noticeId);
        NoticeDO notice = runAs(TENANT_A, "system:notice:create", () -> noticeMapper
            .selectById(noticeId));
        assertThat(notice).isNotNull();
        assertThat(notice.getNoticeUsers()).isNull();
        long messagesBefore = countProbeMessages();

        NoticeDO invalidRecipients = BeanUtil.copyProperties(notice, NoticeDO.class);
        invalidRecipients.setNoticeScope(NoticeScopeEnum.USER);
        invalidRecipients.setNoticeUsers(List.of(String.valueOf(userA), String.valueOf(userB)));
        invalidRecipients.setNoticeMethods(SYSTEM_MESSAGE_METHOD);

        NoticeDO crossTenant = BeanUtil.copyProperties(notice, NoticeDO.class);
        crossTenant.setNoticeScope(NoticeScopeEnum.ALL);
        crossTenant.setNoticeUsers(null);
        crossTenant.setNoticeMethods(SYSTEM_MESSAGE_METHOD);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            BadRequestException invalidException =
                assertThrows(BadRequestException.class,
                    () -> runAsVoid(TENANT_A, "system:notice:create",
                        () -> noticeService.publish(invalidRecipients)));
            assertThat(invalidException.getMessage()).contains("公告通知用户包含无效");

            BadRequestException crossException = assertThrows(
                BadRequestException.class, () -> runAsVoid(TENANT_B, "system:notice:create",
                    () -> noticeService.publish(crossTenant)));
            assertThat(crossException.getMessage()).contains("公告不存在或无权限访问");

            assertThat(countProbeMessages()).as("拒绝发布不得写入消息").isEqualTo(messagesBefore);
            assertThat(countProbeMessageLogs()).isZero();
            webSocketMock.verifyNoInteractions();

            // 成功对照：本租户全员公告发布写入消息并触发全员 WebSocket 推送
            runAsVoid(TENANT_A, "system:notice:create",
                () -> noticeService.publish(crossTenant));
            assertThat(noticeUsersJson(noticeId)).isEqualTo("[]");
            assertThat(countProbeNecessaryMessages(titleA)).as("本租户公告发布应写入消息").isEqualTo(1L);
            assertThat(messageScope(titleA)).isEqualTo(NoticeScopeEnum.ALL.getValue());
            assertThat(messageUsers(titleA)).isEmpty();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(1));
        }
    }

    @Test
    void crossTenantNoticeManagementShouldBeIsolatedWholeBatch() {
        String titleA = probePrefix + "_tenant_a";
        String titleB = probePrefix + "_tenant_b";
        Long noticeA = createNotice(TENANT_A, titleA, NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        Long noticeB = createNotice(TENANT_B, titleB, NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        jdbcTemplate.update("INSERT INTO sys_notice_log (notice_id, user_id, read_time, tenant_id) "
            + "VALUES (?, ?, NOW(), ?)", noticeA, userA, TENANT_A);
        jdbcTemplate.update("INSERT INTO sys_notice_log (notice_id, user_id, read_time, tenant_id) "
            + "VALUES (?, ?, NOW(), ?)", noticeB, userB, TENANT_B);

        NoticeDetailResp detailA = runAs(TENANT_A, "system:notice:get",
            () -> noticeService.get(noticeA));
        assertThat(detailA).isNotNull();
        assertThat(detailA.getTitle()).isEqualTo(titleA);
        assertThat(runAs(TENANT_B, "system:notice:get", () -> noticeService.get(noticeA)))
            .as("他租户公告详情不可见").isNull();

        BasePageResp<NoticeResp> pageA = pageNotices(TENANT_A);
        assertThat(pageA.getList()).extracting(NoticeResp::getId).contains(noticeA)
            .doesNotContain(noticeB);
        BasePageResp<NoticeResp> pageB = pageNotices(TENANT_B);
        assertThat(pageB.getList()).extracting(NoticeResp::getId).contains(noticeB)
            .doesNotContain(noticeA);

        NoticeReq validUpdate = buildReq(probePrefix + "_cross_update", NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        BadRequestException updateException = assertThrows(
            BadRequestException.class, () -> runAsVoid(TENANT_B, "system:notice:update",
                () -> noticeService.update(validUpdate, noticeA)));
        assertThat(updateException.getMessage()).contains("公告不存在或无权限访问");
        assertThat(noticeTitle(noticeA)).isEqualTo(titleA);

        assertThatThrownBy(() -> runAsVoid(TENANT_B, "system:notice:delete",
            () -> noticeService.delete(List.of(noticeA))))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("公告不存在或无权限访问");
        assertThat(noticeDeleted(noticeA)).isZero();
        assertThat(noticeLogCount(noticeA)).isEqualTo(1L);

        // 批量删除中混入他租户公告时整批拒绝，本租户公告及日志保持不变
        assertThatThrownBy(() -> runAsVoid(TENANT_B, "system:notice:delete",
            () -> noticeService.delete(List.of(noticeB, noticeA))))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("公告不存在或无权限访问");
        assertThat(noticeDeleted(noticeB)).as("整批拒绝后本租户公告不得被删除").isZero();
        assertThat(noticeLogCount(noticeB)).isEqualTo(1L);
        assertThat(noticeDeleted(noticeA)).isZero();
        assertThat(noticeLogCount(noticeA)).isEqualTo(1L);

        // 成功对照：删除本租户公告仅清理本租户公告日志
        runAsVoid(TENANT_B, "system:notice:delete",
            () -> noticeService.delete(List.of(noticeB)));
        assertThat(noticeDeleted(noticeB)).isEqualTo(noticeB);
        assertThat(noticeLogCount(noticeB)).isZero();
        assertThat(noticeDeleted(noticeA)).isZero();
        assertThat(noticeLogCount(noticeA)).isEqualTo(1L);
    }

    @Test
    void createShouldCanonicalizeAndDeduplicateRecipientsOnImmediatePublish() {
        String title = probePrefix + "_canonical_create";
        String canonicalId = String.valueOf(userA);
        List<String> nonCanonical = List.of(" " + canonicalId + " ", "0" + canonicalId,
            "+" + canonicalId, canonicalId, " " + canonicalId + " ");

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsRecipient(TENANT_A, userA, () -> {
                NoticeReq req = buildReq(title, NoticeScopeEnum.USER, nonCanonical,
                    NoticeStatusEnum.PUBLISHED);
                Long noticeId = noticeService.create(req);
                assertThat(noticeUserIds(noticeId)).containsExactly(canonicalId);
                assertThat(messageUsers(title)).containsExactly(canonicalId);
                NoticeDetailResp detail = noticeService.getForUser(noticeId, userA);
                assertThat(detail).as("规范化后接收人应可见该公告").isNotNull();
                assertThat(detail.getTitle()).isEqualTo(title);
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessageToAll(anyString(), eq("1")),
                times(1));
            webSocketMock.verify(() -> WebSocketUtils.sendMessage(anyString()), never());
        }
    }

    @Test
    void createShouldNormalizeAllScopeRecipientsOnImmediatePublish() {
        String title = probePrefix + "_all_immediate_publish";
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.ALL, List.of(),
            NoticeStatusEnum.PUBLISHED);

        assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
        assertThat(noticeUsersJson(noticeId)).isEqualTo("[]");
        assertThat(countProbeNecessaryMessages(title)).isEqualTo(1L);
        assertThat(messageScope(title)).isEqualTo(NoticeScopeEnum.ALL.getValue());
        assertThat(messageUsers(title)).isEmpty();
    }

    @Test
    void updateShouldNormalizeAllScopeRecipientsAndPublishOnce() {
        String omittedTitle = probePrefix + "_draft_user_to_all_omitted";
        String emptyTitle = probePrefix + "_draft_user_to_all_empty";
        Long omittedNotice = createNotice(TENANT_A, omittedTitle + "_old", NoticeScopeEnum.USER,
            List.of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);
        Long emptyNotice = createNotice(TENANT_A, emptyTitle + "_old", NoticeScopeEnum.USER,
            List.of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(buildReq(omittedTitle, NoticeScopeEnum.ALL, null,
                    NoticeStatusEnum.PUBLISHED), omittedNotice));
            assertThat(noticeUsersJson(omittedNotice)).isEqualTo("[]");
            assertThat(noticeStatus(omittedNotice))
                .isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
            assertThat(countProbeNecessaryMessages(omittedTitle)).isEqualTo(1L);
            assertThat(messageScope(omittedTitle)).isEqualTo(NoticeScopeEnum.ALL.getValue());
            assertThat(messageUsers(omittedTitle)).isEmpty();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(1));
            webSocketMock.verify(() -> WebSocketUtils.sendMessageToAll(anyString(), eq("1")),
                never());

            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(buildReq(emptyTitle, NoticeScopeEnum.ALL, List.of(),
                    NoticeStatusEnum.PUBLISHED), emptyNotice));
            assertThat(noticeUsersJson(emptyNotice)).isEqualTo("[]");
            assertThat(noticeStatus(emptyNotice)).isEqualTo(NoticeStatusEnum.PUBLISHED.getValue());
            assertThat(countProbeNecessaryMessages(emptyTitle)).isEqualTo(1L);
            assertThat(messageScope(emptyTitle)).isEqualTo(NoticeScopeEnum.ALL.getValue());
            assertThat(messageUsers(emptyTitle)).isEmpty();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(2));
        }
    }

    @Test
    void updateShouldNormalizeResidualRecipientsWhenEditingPublishedAllNotice() {
        String omittedOldTitle = probePrefix + "_published_all_residual_omitted_old";
        String omittedTitle = probePrefix + "_published_all_residual_omitted";
        String echoedOldTitle = probePrefix + "_published_all_residual_echoed_old";
        String echoedTitle = probePrefix + "_published_all_residual_echoed";
        Long omittedNotice = createPublishedAllWithResidual(omittedOldTitle, userA);
        Long echoedNotice = createPublishedAllWithResidual(echoedOldTitle, userA);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(buildReq(omittedTitle, NoticeScopeEnum.ALL, null,
                    NoticeStatusEnum.PUBLISHED), omittedNotice));
            assertThat(noticeUsersJson(omittedNotice)).isEqualTo("[]");
            assertThat(noticeTitle(omittedNotice)).isEqualTo(omittedTitle);
            assertThat(countProbeNecessaryMessages(omittedTitle)).isEqualTo(1L);
            assertThat(messageUsers(omittedTitle)).isEmpty();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(1));

            NoticeReq echoedReq = buildReq(echoedTitle, NoticeScopeEnum.ALL,
                List.of(String.valueOf(userA)), NoticeStatusEnum.PUBLISHED);
            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(echoedReq, echoedNotice));
            assertThat(noticeUsersJson(echoedNotice)).isEqualTo("[]");
            assertThat(noticeTitle(echoedNotice)).isEqualTo(echoedTitle);
            assertThat(countProbeNecessaryMessages(echoedTitle)).isEqualTo(1L);
            assertThat(messageUsers(echoedTitle)).isEmpty();
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(2));
        }
    }

    @Test
    void updateShouldRejectArbitraryRecipientsWhenEditingPublishedAllNotice() {
        String oldTitle = probePrefix + "_published_all_residual_reject_old";
        String newTitle = probePrefix + "_published_all_residual_reject_new";
        Long noticeId = createPublishedAllWithResidual(oldTitle, userA);
        long messagesBefore = countProbeMessages();

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            NoticeReq req = buildReq(newTitle, NoticeScopeEnum.ALL,
                List.of(String.valueOf(userB)), NoticeStatusEnum.PUBLISHED);
            BadRequestException exception = assertThrows(BadRequestException.class,
                () -> runAsVoid(TENANT_A, "system:notice:update",
                    () -> noticeService.update(req, noticeId)));
            assertThat(exception.getMessage()).contains("选择全部用户时不允许指定通知用户");
            assertThat(noticeTitle(noticeId)).isEqualTo(oldTitle);
            assertThat(noticeUsersJson(noticeId)).contains(String.valueOf(userA));
            assertThat(countProbeMessages()).isEqualTo(messagesBefore);
            webSocketMock.verifyNoInteractions();
        }
    }

    @Test
    void updateShouldAllowEditingPublishedUserNoticeAfterRecipientSoftDeleted() {
        Long recipient = insertUser(TENANT_A, "recipient");
        String oldTitle = probePrefix + "_published_user_deleted_old";
        String newTitle = probePrefix + "_published_user_deleted_new";
        Long noticeId = createNotice(TENANT_A, oldTitle, NoticeScopeEnum.USER,
            List.of(String.valueOf(userA), String.valueOf(recipient)),
            NoticeStatusEnum.PUBLISHED);
        assertThat(countProbeNecessaryMessages(oldTitle)).isEqualTo(1L);
        jdbcTemplate.update("UPDATE sys_user SET deleted = id WHERE id = ?", recipient);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsRecipient(TENANT_A, userA, () -> {
                NoticeReq req = buildReq(newTitle, NoticeScopeEnum.USER,
                    List.of(String.valueOf(userA), String.valueOf(recipient)),
                    NoticeStatusEnum.PUBLISHED);
                noticeService.update(req, noticeId);
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessageToAll(anyString(), eq("1")),
                times(1));
        }

        assertThat(noticeTitle(noticeId)).isEqualTo(newTitle);
        assertThat(noticeUserIds(noticeId)).containsExactly(String.valueOf(userA),
            String.valueOf(recipient));
        assertThat(countProbeNecessaryMessages(newTitle)).isEqualTo(1L);
        assertThat(messageUsers(newTitle)).containsExactly(String.valueOf(userA),
            String.valueOf(recipient));
    }

    @Test
    void updateShouldRejectRecipientChangeForPublishedUserNotice() {
        String oldTitle = probePrefix + "_published_user_tamper_old";
        String newTitle = probePrefix + "_published_user_tamper_new";
        Long noticeId = createNotice(TENANT_A, oldTitle, NoticeScopeEnum.USER,
            List.of(String.valueOf(userA)), NoticeStatusEnum.PUBLISHED);
        long messagesBefore = countProbeMessages();

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            NoticeReq req = buildReq(newTitle, NoticeScopeEnum.USER,
                List.of(String.valueOf(deletedUserA)), NoticeStatusEnum.PUBLISHED);
            assertThatThrownBy(() -> runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(req, noticeId)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("公告已发布，不允许修改通知用户");
            assertThat(noticeTitle(noticeId)).isEqualTo(oldTitle);
            assertThat(noticeUserIds(noticeId)).containsExactly(String.valueOf(userA));
            assertThat(countProbeMessages()).isEqualTo(messagesBefore);
            webSocketMock.verifyNoInteractions();
        }
    }

    @Test
    void updateShouldRejectInvalidRecipientsForDraftAndPendingUserNotices() {
        String title = probePrefix + "_strict_recipients";
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.USER,
            List.of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);
        List<List<String>> invalidRecipients = List.of(List.of(String.valueOf(deletedUserA)),
            List.of(String.valueOf(userB)), List.of("999999999"));

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            for (List<String> recipients : invalidRecipients) {
                NoticeReq draftReq = buildReq(title, NoticeScopeEnum.USER, recipients,
                    NoticeStatusEnum.DRAFT);
                assertThatThrownBy(() -> runAsVoid(TENANT_A, "system:notice:update",
                    () -> noticeService.update(draftReq, noticeId)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("公告通知用户包含无效");
            }
            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(buildReq(title, NoticeScopeEnum.USER,
                    List.of(String.valueOf(userA)), NoticeStatusEnum.DRAFT), noticeId));
            assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.DRAFT.getValue());

            NoticeReq pendingReq = buildReq(title, NoticeScopeEnum.USER,
                List.of(String.valueOf(userA)), NoticeStatusEnum.PUBLISHED);
            pendingReq.setIsTiming(true);
            pendingReq.setPublishTime(LocalDateTime.now().plusDays(1));
            runAsVoid(TENANT_A, "system:notice:update",
                () -> noticeService.update(pendingReq, noticeId));
            assertThat(noticeStatus(noticeId)).isEqualTo(NoticeStatusEnum.PENDING.getValue());

            for (List<String> recipients : invalidRecipients) {
                NoticeReq pendingInvalidReq = buildReq(title, NoticeScopeEnum.USER, recipients,
                    NoticeStatusEnum.PUBLISHED);
                pendingInvalidReq.setIsTiming(true);
                pendingInvalidReq.setPublishTime(LocalDateTime.now().plusDays(1));
                assertThatThrownBy(() -> runAsVoid(TENANT_A, "system:notice:update",
                    () -> noticeService.update(pendingInvalidReq, noticeId)))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("公告通知用户包含无效");
            }
            assertThat(noticeTitle(noticeId)).isEqualTo(title);
            assertThat(countProbeNecessaryMessages(title)).isZero();
            webSocketMock.verifyNoInteractions();
        }
    }

    @Test
    void publishShouldRejectDeletedRecipientAndAllowExistingRecipient() {
        String title = probePrefix + "_publish_deleted_recipient";
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.USER,
            List.of(String.valueOf(userA)), NoticeStatusEnum.DRAFT);
        jdbcTemplate.update("UPDATE sys_notice SET notice_users = ?, status = ? WHERE id = ?",
            JSONUtil.toJsonStr(List.of(String.valueOf(deletedUserA))),
            NoticeStatusEnum.PENDING.getValue(), noticeId);
        NoticeDO notice = runAs(TENANT_A, "system:notice:create",
            () -> noticeMapper.selectById(noticeId));
        long messagesBefore = countProbeMessages();

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            assertThatThrownBy(() -> runAsVoid(TENANT_A, "system:notice:create",
                () -> noticeService.publish(notice)))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("公告通知用户包含无效");
            assertThat(countProbeMessages()).isEqualTo(messagesBefore);
            webSocketMock.verifyNoInteractions();

            jdbcTemplate.update("UPDATE sys_notice SET notice_users = ? WHERE id = ?",
                JSONUtil.toJsonStr(List.of(String.valueOf(userA))), noticeId);
            NoticeDO validNotice = runAs(TENANT_A, "system:notice:create",
                () -> noticeMapper.selectById(noticeId));
            runAsVoid(TENANT_A, "system:notice:create",
                () -> noticeService.publish(validNotice));
            assertThat(countProbeNecessaryMessages(title)).isEqualTo(1L);
        }
    }

    @Test
    void updateShouldCanonicalizeRecipientsAndPushOnce() {
        String draftTitle = probePrefix + "_canonical_update_draft";
        String publishedTitle = probePrefix + "_canonical_update_published";
        String canonicalId = String.valueOf(userA);
        Long noticeId = createNotice(TENANT_A, draftTitle, NoticeScopeEnum.USER, List.of(" "
            + canonicalId + " ", "0" + canonicalId, "+" + canonicalId,
            canonicalId), NoticeStatusEnum.DRAFT);
        assertThat(noticeUserIds(noticeId)).containsExactly(canonicalId);
        assertThat(countProbeNecessaryMessages(draftTitle)).isZero();

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsRecipient(TENANT_A, userA, () -> {
                NoticeReq req = buildReq(publishedTitle, NoticeScopeEnum.USER,
                    List.of(" " + canonicalId + " ", "0" + canonicalId, "+" + canonicalId),
                    NoticeStatusEnum.PUBLISHED);
                noticeService.update(req, noticeId);
                assertThat(noticeUserIds(noticeId)).containsExactly(canonicalId);
                assertThat(messageUsers(publishedTitle)).containsExactly(canonicalId);
                assertThat(noticeService.getForUser(noticeId, userA)).isNotNull();
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessageToAll(anyString(), eq("1")),
                times(1));
            webSocketMock.verify(() -> WebSocketUtils.sendMessage(anyString()), never());
        }
    }

    @Test
    void publishShouldCanonicalizeLoadedRecipientsAndMessage() {
        String title = probePrefix + "_canonical_publish";
        String canonicalId = String.valueOf(userA);
        List<String> nonCanonical = List.of(" " + canonicalId + " ", "0" + canonicalId,
            "+" + canonicalId);
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.USER, List
            .of(canonicalId), NoticeStatusEnum.DRAFT);
        jdbcTemplate.update("UPDATE sys_notice SET notice_users = ?, status = ? WHERE id = ?",
            JSONUtil.toJsonStr(nonCanonical), NoticeStatusEnum.PUBLISHED.getValue(), noticeId);
        NoticeDO notice = runAs(TENANT_A, "system:notice:create",
            () -> noticeMapper.selectById(noticeId));
        assertThat(notice.getNoticeUsers()).containsExactlyElementsOf(nonCanonical);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            runAsRecipient(TENANT_A, userA, () -> {
                noticeService.publish(notice);
                assertThat(noticeUserIds(noticeId)).containsExactly(canonicalId);
                assertThat(messageUsers(title)).containsExactly(canonicalId);
                assertThat(noticeService.getForUser(noticeId, userA)).isNotNull();
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessageToAll(anyString(), eq("1")),
                times(1));
        }
    }

    @Test
    void createShouldDeferPushUntilCommitAndSkipPushOnRollback() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        String commitTitle = probePrefix + "_tx_commit";
        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            transactionTemplate.executeWithoutResult(status -> {
                runAsVoid(TENANT_A, "system:notice:create",
                    () -> noticeService.create(buildReq(commitTitle, NoticeScopeEnum.ALL, null,
                        NoticeStatusEnum.PUBLISHED)));
                webSocketMock.verifyNoInteractions();
            });
            webSocketMock.verify(() -> WebSocketUtils.sendMessage("1"), times(1));
            assertThat(countProbeNecessaryMessages(commitTitle)).isEqualTo(1L);
        }

        String rollbackTitle = probePrefix + "_tx_rollback";
        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            assertThrows(IllegalStateException.class, () -> transactionTemplate
                .executeWithoutResult(status -> {
                    runAsVoid(TENANT_A, "system:notice:create",
                        () -> noticeService.create(buildReq(rollbackTitle, NoticeScopeEnum.ALL,
                            null, NoticeStatusEnum.PUBLISHED)));
                    webSocketMock.verifyNoInteractions();
                    throw new IllegalStateException("force rollback");
                }));
            assertThat(countProbeNecessaryMessages(rollbackTitle)).isZero();
            assertThat(countProbeNotices()).as("回滚后不得残留本次已回滚公告").isEqualTo(1L);
            webSocketMock.verifyNoInteractions();
        }
    }

    @Test
    void publishShouldSkipPushWhenTransactionRollsBack() {
        String title = probePrefix + "_publish_tx_rollback";
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        NoticeDO notice = runAs(TENANT_A, "system:notice:create",
            () -> noticeMapper.selectById(noticeId));
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);

        try (MockedStatic<WebSocketUtils> webSocketMock = mockStatic(WebSocketUtils.class)) {
            assertThrows(IllegalStateException.class, () -> transactionTemplate
                .executeWithoutResult(status -> {
                    runAsVoid(TENANT_A, "system:notice:create",
                        () -> noticeService.publish(notice));
                    webSocketMock.verifyNoInteractions();
                    throw new IllegalStateException("force rollback");
                }));
            assertThat(countProbeNecessaryMessages(title)).isZero();
            webSocketMock.verifyNoInteractions();
        }
    }

    private void runAsRecipient(Long tenantId, Long userId, Runnable action) {
        SaTokenContext previousSa = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        try {
            StpUtil.login(userId,
                new SaLoginParameter().setExtraData(Map.of("tenantId", tenantId)));
            UserContext editor = new UserContext();
            editor.setId(userId);
            editor.setPermissions(Set.of());
            UserContextHolder.setContext(editor, false);
            TenantUtils.execute(tenantId, action);
        } finally {
            try {
                StpUtil.logout();
            } finally {
                UserContextHolder.clearContext();
                SaTokenContextMockUtil.clearContext();
                SaManager.setSaTokenContext(previousSa);
                TenantContextHolder.clear();
            }
        }
    }

    private List<String> noticeUserIds(Long noticeId) {
        String noticeUsers = noticeUsersJson(noticeId);
        return noticeUsers == null ? List.of() : JSONUtil.toList(noticeUsers, String.class);
    }

    private String noticeUsersJson(Long noticeId) {
        return jdbcTemplate.queryForObject("SELECT notice_users FROM sys_notice WHERE id = ?",
            String.class, noticeId);
    }

    private Long createPublishedAllWithResidual(String title, Long residualUserId) {
        Long noticeId = createNotice(TENANT_A, title, NoticeScopeEnum.ALL, null,
            NoticeStatusEnum.DRAFT);
        jdbcTemplate.update("UPDATE sys_notice SET notice_users = ?, status = ?, "
            + "publish_time = NOW() WHERE id = ?",
            JSONUtil.toJsonStr(List.of(String.valueOf(residualUserId))),
            NoticeStatusEnum.PUBLISHED.getValue(), noticeId);
        return noticeId;
    }

    private List<String> messageUsers(String noticeTitle) {
        String users = jdbcTemplate.queryForObject(
            "SELECT users FROM sys_message WHERE content LIKE CONCAT('%', ?, '%') LIMIT 1",
            String.class, noticeTitle);
        return users == null ? List.of() : JSONUtil.toList(users, String.class);
    }

    private Integer messageScope(String noticeTitle) {
        return jdbcTemplate.queryForObject(
            "SELECT scope FROM sys_message WHERE content LIKE CONCAT('%', ?, '%') LIMIT 1",
            Integer.class, noticeTitle);
    }

    private NoticeReq buildReq(String title, NoticeScopeEnum scope, List<String> users,
        NoticeStatusEnum status) {
        NoticeReq req = new NoticeReq();
        req.setTitle(title);
        req.setContent("qa_notice_content_" + probeToken);
        req.setType("1");
        req.setNoticeScope(scope);
        req.setNoticeUsers(users);
        req.setNoticeMethods(SYSTEM_MESSAGE_METHOD);
        req.setIsTiming(false);
        req.setStatus(status);
        return req;
    }

    private Long createNotice(Long tenantId, String title, NoticeScopeEnum scope,
        List<String> users, NoticeStatusEnum status) {
        NoticeReq req = buildReq(title, scope, users, status);
        return runAs(tenantId, "system:notice:create", () -> noticeService.create(req));
    }

    private BasePageResp<NoticeResp> pageNotices(Long tenantId) {
        PageQuery pageQuery = new PageQuery();
        pageQuery.setPage(1);
        pageQuery.setSize(100);
        return runAs(tenantId, "system:notice:page", () -> noticeService.page(new NoticeQuery(),
            pageQuery));
    }

    private <T> T runAs(Long tenantId, String permission, Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        PlatformTranslationFixture.run(tenantId, permission, () -> result.set(action.get()));
        return result.get();
    }

    private void runAsVoid(Long tenantId, String permission, Runnable action) {
        PlatformTranslationFixture.run(tenantId, permission, action);
    }

    private Long insertUser(Long tenantId, String suffix) {
        String username = probePrefix + "_" + suffix;
        jdbcTemplate.update("INSERT INTO sys_user (username, nickname, gender, status, is_system, "
            + "dept_id, create_time, deleted, tenant_id) VALUES (?, ?, 0, 1, b'0', 1, NOW(), 0, ?)",
            username, "nick_" + suffix + "_" + probeToken, tenantId);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE username = ?", Long.class,
            username);
    }

    private String likePrefix() {
        return probePrefix.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    private void cleanProbeData() {
        String pattern = likePrefix();
        jdbcTemplate.update("DELETE FROM sys_message_log WHERE message_id IN "
            + "(SELECT id FROM sys_message WHERE content LIKE ? ESCAPE '!')", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice_log WHERE notice_id IN "
            + "(SELECT id FROM sys_notice WHERE title LIKE ? ESCAPE '!')", pattern);
        jdbcTemplate.update("DELETE FROM sys_message WHERE content LIKE ? ESCAPE '!'", pattern);
        jdbcTemplate.update("DELETE FROM sys_notice WHERE title LIKE ? ESCAPE '!'", pattern);
        jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE ? ESCAPE '!'", pattern);
    }

    private long countProbeNotices() {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notice WHERE title LIKE ? ESCAPE '!'", Long.class,
            likePrefix());
    }

    private long countProbeMessages() {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message WHERE content LIKE ? ESCAPE '!'", Long.class,
            likePrefix());
    }

    private long countProbeMessageLogs() {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_message_log WHERE message_id "
            + "IN (SELECT id FROM sys_message WHERE content LIKE ? ESCAPE '!')", Long.class,
            likePrefix());
    }

    private long countProbeNecessaryMessages(String noticeTitle) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_message WHERE content LIKE CONCAT('%', ?, '%')",
            Long.class, noticeTitle);
    }

    private Long noticeTenantId(Long noticeId) {
        return jdbcTemplate.queryForObject("SELECT tenant_id FROM sys_notice WHERE id = ?",
            Long.class, noticeId);
    }

    private String noticeTitle(Long noticeId) {
        return jdbcTemplate.queryForObject("SELECT title FROM sys_notice WHERE id = ?",
            String.class, noticeId);
    }

    private int noticeStatus(Long noticeId) {
        Integer value = jdbcTemplate.queryForObject("SELECT status FROM sys_notice WHERE id = ?",
            Integer.class, noticeId);
        return value == null ? 0 : value;
    }

    private long noticeDeleted(Long noticeId) {
        Long value = jdbcTemplate.queryForObject("SELECT deleted FROM sys_notice WHERE id = ?",
            Long.class, noticeId);
        return value == null ? -1L : value;
    }

    private long noticeLogCount(Long noticeId) {
        return jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_notice_log WHERE notice_id = ?", Long.class, noticeId);
    }
}

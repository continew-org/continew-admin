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

package top.continew.admin.api;

import static org.assertj.core.api.Assertions.assertThat;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * 消息与公告接收端数据边界 API 测试（L3）
 *
 * <p>
 * 覆盖个人删除仅影响当前收件人、共享消息本体保留、已读与详情不会复活或泄露他人消息，
 * 公告详情与已读仅对已发布且当前用户为接收人的公告生效，以及匿名访问拒绝与越权请求无副作用。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class MessageNoticeBoundaryApiTest extends L3FixtureSupport {

    private static final String MESSAGE_PATH = "/user/message";
    private static final String NOTICE_PATH = MESSAGE_PATH + "/notice";

    private String prefix;
    private Long roleId;
    private Long userAId;
    private Long userBId;

    @AfterEach
    void cleanUpProbeData() {
        if (prefix == null) {
            return;
        }
        String probePrefix = prefix;
        Assertions.assertAll("清理消息公告探针数据",
            () -> execMysql("DELETE FROM sys_message_log WHERE message_id IN "
                + "(SELECT id FROM sys_message WHERE title LIKE '" + probePrefix + "%')"),
            () -> execMysql("DELETE FROM sys_message WHERE title LIKE '" + probePrefix + "%'"),
            () -> execMysql("DELETE FROM sys_notice_log WHERE notice_id IN "
                + "(SELECT id FROM sys_notice WHERE title LIKE '" + probePrefix + "%')"),
            () -> execMysql("DELETE FROM sys_notice WHERE title LIKE '" + probePrefix + "%'"),
            () -> {
                List<Long> userIds = Stream.of(userAId, userBId).filter(Objects::nonNull).toList();
                if (userIds.isEmpty()) {
                    return;
                }
                String idList = userIds.stream().map(String::valueOf)
                    .collect(java.util.stream.Collectors.joining(","));
                execMysql("DELETE FROM sys_message_log WHERE user_id IN (" + idList + ")");
                execMysql("DELETE FROM sys_notice_log WHERE user_id IN (" + idList + ")");
            },
            () -> {
                try {
                    useTenant(DEFAULT_TENANT_ID);
                    loginAsDefaultAdmin();
                    List<Long> userIds =
                        Stream.of(userAId, userBId).filter(Objects::nonNull).toList();
                    if (!userIds.isEmpty()) {
                        deleteQuietly(USER_PATH, Map.of("ids", userIds));
                    }
                    if (roleId != null) {
                        deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
                    }
                } catch (Exception e) {
                    log.warn("清理消息公告探针用户失败：{}", e.getMessage());
                }
            });
    }

    @Test
    void recipientBoundaryAndPersonalDeleteBoundary() {
        String suffix = String.valueOf(System.currentTimeMillis() % 1000000000L);
        prefix = "qamnbapi" + suffix;
        String roleName = "QA-MNB-" + suffix;
        String roleCode = "qa_mnb_" + suffix;
        String usernameA = "qa_mnb_a_" + suffix;
        String usernameB = "qa_mnb_b_" + suffix;
        String passwordA = "QaMnb1" + suffix;
        String passwordB = "QaMnb2" + suffix;
        useTenant(DEFAULT_TENANT_ID);
        loginAsDefaultAdmin();
        roleId = createRole(roleName, roleCode);
        userAId = createUser(usernameA, "QA_A_" + suffix, passwordA, List.of(roleId));
        userBId = createUser(usernameB, "QA_B_" + suffix, passwordB, List.of(roleId));
        String tokenA = login(usernameA, passwordA);
        String tokenB = login(usernameB, passwordB);

        int unreadA0 = unreadTotal(tokenA);
        int unreadB0 = unreadTotal(tokenB);

        long allMessageId = insertMessage(prefix + "all", 1, null);
        long multiMessageId = insertMessage(prefix + "multi", 2,
            "JSON_ARRAY('" + userAId + "','" + userBId + "')");
        long otherOnlyMessageId = insertMessage(prefix + "other", 2,
            "JSON_ARRAY('" + userBId + "')");
        long draftNoticeId = insertNotice(prefix + "draft", 1, 1, null);
        long pendingNoticeId = insertNotice(prefix + "pending", 2, 1, null);
        long allNoticeId = insertNotice(prefix + "noticeall", 3, 1, null);
        long userNoticeId = insertNotice(prefix + "noticeuser", 3, 2,
            "JSON_ARRAY('" + userBId + "')");

        // 正例对照：B 读取共享多人消息与公告详情，产生已读记录
        assertThat(messageDetail(tokenB, multiMessageId).jsonPath().getString("data.title"))
            .isEqualTo(prefix + "multi");
        assertBizOk(noticeDetail(tokenB, userNoticeId));

        assertBizOk(asToken(tokenA).contentType(ContentType.JSON)
            .body(Map.of("ids", List.of(allMessageId, multiMessageId, otherOnlyMessageId)))
            .delete(MESSAGE_PATH));
        assertMessagePersonalDeletePersisted(allMessageId, multiMessageId, otherOnlyMessageId,
            tokenA, tokenB, unreadA0, unreadB0);
        assertMessageDetailBoundary(tokenA, tokenB, allMessageId, multiMessageId,
            otherOnlyMessageId);
        assertReadAndReadAllBoundary(tokenA, tokenB, allMessageId, multiMessageId,
            otherOnlyMessageId, unreadA0, unreadB0);
        assertNoticeBoundary(tokenA, tokenB, draftNoticeId, pendingNoticeId, allNoticeId,
            userNoticeId);
        assertAnonymousRejected(allNoticeId);
    }

    private void assertMessagePersonalDeletePersisted(long allMessageId, long multiMessageId,
        long otherOnlyMessageId, String tokenA, String tokenB, int unreadA0, int unreadB0) {
        Assertions.assertEquals(3, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message WHERE id IN (" + allMessageId + ","
                + multiMessageId + "," + otherOnlyMessageId + ") AND deleted = 0"),
            "个人删除不得删除共享消息本体");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = " + allMessageId
                + " AND user_id = " + userAId),
            "A 删除未读全员消息应写入个人删除状态");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + allMessageId
                + " AND user_id = " + userAId + " AND read_time IS NOT NULL"),
            "删除未读消息不应伪造已读时间");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = " + multiMessageId
                + " AND user_id = " + userAId),
            "A 删除多人消息应仅标记本人记录");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = " + multiMessageId
                + " AND user_id = " + userBId),
            "其他收件人的已读记录不得被清理");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + multiMessageId
                + " AND user_id = " + userBId + " AND read_time IS NOT NULL"),
            "其他收件人的已读时间必须保留");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + otherOnlyMessageId
                + " AND user_id = " + userAId),
            "非收件人删除不得写入日志");
        Assertions.assertEquals(unreadA0, unreadTotal(tokenA),
            "A 删除后未读数应回到其余未读基线");
        Assertions.assertEquals(unreadB0 + 2, unreadTotal(tokenB),
            "B 的未读数不得受 A 个人删除影响（多读的一条多人消息已读）");
    }

    private void assertMessageDetailBoundary(String tokenA, String tokenB, long allMessageId,
        long multiMessageId, long otherOnlyMessageId) {
        assertMessageUnavailable(messageDetail(tokenA, allMessageId));
        assertMessageUnavailable(messageDetail(tokenA, multiMessageId));
        assertMessageUnavailable(messageDetail(tokenA, otherOnlyMessageId));
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + otherOnlyMessageId
                + " AND user_id = " + userAId),
            "越权详情请求不得写入已读记录");
        assertMessageDetailOk(tokenB, allMessageId, prefix + "all");
        assertMessageDetailOk(tokenB, multiMessageId, prefix + "multi");
        assertMessageDetailOk(tokenB, otherOnlyMessageId, prefix + "other");
        assertThat(messagePageIds(tokenA, prefix))
            .as("A 的分页列表不得包含本人已删除消息或他人专属消息").isEmpty();
        assertThat(messagePageIds(tokenB, prefix)).contains(allMessageId, multiMessageId,
            otherOnlyMessageId);
    }

    private void assertReadAndReadAllBoundary(String tokenA, String tokenB, long allMessageId,
        long multiMessageId, long otherOnlyMessageId, int unreadA0, int unreadB0) {
        long readableProbeId =
            insertMessage(prefix + "readable", 2, "JSON_ARRAY('" + userAId + "')");
        Assertions.assertEquals(unreadA0 + 1, unreadTotal(tokenA), "新增可读消息后未读数应加一");
        assertBizOk(asToken(tokenA).contentType(ContentType.JSON)
            .body(Map.of("ids",
                List.of(allMessageId, multiMessageId, otherOnlyMessageId, readableProbeId)))
            .patch(MESSAGE_PATH + "/read"));
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + readableProbeId
                + " AND user_id = " + userAId + " AND is_deleted = 0 "
                + "AND read_time IS NOT NULL"),
            "混合批次已读应写入可读消息的已读记录");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id IN (" + allMessageId + ","
                + multiMessageId + ") AND user_id = " + userAId + " AND read_time IS NOT NULL"),
            "已读操作不得为个人已删除消息补写读取时间");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + otherOnlyMessageId
                + " AND user_id = " + userAId),
            "越权消息不得因已读操作落日志");
        Assertions.assertEquals(unreadA0, unreadTotal(tokenA),
            "混合批次已读后 A 的未读数应回到基线");

        long readAllProbeId = insertMessage(prefix + "readall", 2,
            "JSON_ARRAY('" + userAId + "','" + userBId + "')");
        Assertions.assertEquals(unreadA0 + 1, unreadTotal(tokenA),
            "新增共享未读消息后 A 的未读数应加一");
        Assertions.assertEquals(unreadB0 + 1, unreadTotal(tokenB),
            "新增共享未读消息后 B 的未读数应加一");
        assertBizOk(asToken(tokenA).patch(MESSAGE_PATH + "/readAll"));
        Assertions.assertEquals(0, unreadTotal(tokenA), "全部已读后 A 的未读数应为 0");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + readAllProbeId
                + " AND user_id = " + userAId + " AND is_deleted = 0 "
                + "AND read_time IS NOT NULL"),
            "全部已读应写入 A 的已读记录");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + readAllProbeId
                + " AND user_id = " + userBId),
            "A 的全部已读不得为 B 写入已读记录");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = " + allMessageId
                + " AND user_id = " + userAId),
            "已读操作不得复活个人已删除消息");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT is_deleted FROM sys_message_log WHERE message_id = " + multiMessageId
                + " AND user_id = " + userAId),
            "已读操作不得复活个人已删除消息");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id IN (" + allMessageId + ","
                + multiMessageId + ") AND user_id = " + userAId + " AND read_time IS NOT NULL"),
            "全部已读不得为个人已删除消息补写读取时间");
        Assertions.assertEquals(unreadB0 + 1, unreadTotal(tokenB),
            "A 的全部已读不得影响 B 的未读数");
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_message_log WHERE message_id = " + otherOnlyMessageId
                + " AND user_id = " + userAId),
            "全部已读不得为越权消息落日志");
    }

    private void assertNoticeBoundary(String tokenA, String tokenB, long draftNoticeId,
        long pendingNoticeId, long allNoticeId, long userNoticeId) {
        assertNoticeUnavailable(noticeDetail(tokenA, draftNoticeId));
        assertNoticeUnavailable(noticeDetail(tokenA, pendingNoticeId));
        assertNoticeUnavailable(noticeDetail(tokenA, userNoticeId));
        Assertions.assertEquals(0, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_notice_log WHERE notice_id IN (" + draftNoticeId + ","
                + pendingNoticeId + "," + userNoticeId + ") AND user_id = " + userAId),
            "草稿、待发布与非接收人公告不得写入已读记录");
        Response allNoticeDetail = noticeDetail(tokenA, allNoticeId);
        assertBizOk(allNoticeDetail);
        Assertions.assertEquals(prefix + "noticeall",
            allNoticeDetail.jsonPath().getString("data.title"));
        assertBizOk(noticeDetail(tokenA, allNoticeId));
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_notice_log WHERE notice_id = " + allNoticeId
                + " AND user_id = " + userAId),
            "重复读取公告应保持单条已读记录");
        Assertions.assertEquals(1, queryMysqlInt(
            "SELECT COUNT(*) FROM sys_notice_log WHERE notice_id = " + userNoticeId
                + " AND user_id = " + userBId),
            "B 读取专属公告应写入本人已读记录");
        assertThat(noticePageIds(tokenA, prefix)).containsExactly(allNoticeId);
        assertThat(noticePageIds(tokenB, prefix)).contains(allNoticeId, userNoticeId)
            .doesNotContain(draftNoticeId, pendingNoticeId);
        List<Long> unreadNoticeIdsA = noticeUnreadIds(tokenA, "POPUP");
        Assertions.assertFalse(
            unreadNoticeIdsA.contains(draftNoticeId) || unreadNoticeIdsA.contains(pendingNoticeId)
                || unreadNoticeIdsA.contains(userNoticeId)
                || unreadNoticeIdsA.contains(allNoticeId),
            "草稿、待发布、非接收人和已读公告不应出现在 A 的未读列表");
        assertThat(noticeUnreadIds(tokenB, "POPUP")).contains(allNoticeId)
            .doesNotContain(draftNoticeId, pendingNoticeId, userNoticeId);
    }

    private void assertAnonymousRejected(long allNoticeId) {
        Assertions.assertEquals(401,
            given().header("X-Tenant-Id", "0").get(MESSAGE_PATH + "/unread").statusCode(),
            "匿名查询未读消息应返回 401");
        Assertions.assertEquals(401,
            given().header("X-Tenant-Id", "0").get(NOTICE_PATH + "/" + allNoticeId).statusCode(),
            "匿名查询公告详情应返回 401");
    }

    private long insertMessage(String title, int scope, String usersExpr) {
        execMysql("INSERT INTO sys_message (title, content, type, path, scope, users, "
            + "create_time, deleted, tenant_id) VALUES ('" + title
            + "', 'probe content', 1, NULL, " + scope + ", "
            + (usersExpr == null ? "NULL" : usersExpr) + ", NOW(), 0, 0)");
        return queryMysqlLong("SELECT id FROM sys_message WHERE title = '" + title + "'");
    }

    private long insertNotice(String title, int status, int scope, String usersExpr) {
        String publishTimeSql =
            status == 2 ? "DATE_ADD(NOW(), INTERVAL 1 DAY)" : "NOW()";
        execMysql("INSERT INTO sys_notice (title, content, type, notice_scope, notice_users, "
            + "notice_methods, is_timing, publish_time, is_top, status, create_user, create_time, "
            + "deleted, tenant_id) VALUES ('" + title + "', 'probe notice', '1', " + scope + ", "
            + (usersExpr == null ? "NULL" : usersExpr) + ", JSON_ARRAY(2), b'0', "
            + publishTimeSql + ", b'0', " + status + ", 1, NOW(), 0, 0)");
        return queryMysqlLong("SELECT id FROM sys_notice WHERE title = '" + title + "'");
    }

    private int unreadTotal(String token) {
        Response response = asToken(token).get(MESSAGE_PATH + "/unread");
        assertBizOk(response);
        return response.jsonPath().getInt("data.total");
    }

    private Response messageDetail(String token, long messageId) {
        return asToken(token).get(MESSAGE_PATH + "/" + messageId);
    }

    private void assertMessageDetailOk(String token, long messageId, String expectedTitle) {
        Response response = messageDetail(token, messageId);
        assertBizOk(response);
        Assertions.assertEquals(expectedTitle, response.jsonPath().getString("data.title"));
        Assertions.assertEquals(Boolean.TRUE, response.jsonPath().getBoolean("data.isRead"));
    }

    private void assertMessageUnavailable(Response response) {
        Assertions.assertEquals(200, response.statusCode());
        Assertions.assertNotNull(response.jsonPath().getString("code"));
        Assertions.assertNotEquals("0", response.jsonPath().getString("code"));
        Assertions.assertNull(response.jsonPath().get("data"), "消息越权响应不得返回 data");
        Assertions.assertTrue(response.jsonPath().getString("msg").contains("消息不存在或无权限访问"),
            "消息越权响应应统一为不可用: " + sanitize(response.getBody().asString()));
    }

    private List<Long> messagePageIds(String token, String titlePrefix) {
        Response response = asToken(token).queryParam("page", 1)
            .queryParam("size", 100)
            .queryParam("title", titlePrefix)
            .get(MESSAGE_PATH);
        assertBizOk(response);
        return response.jsonPath().getList("data.list.id", Long.class);
    }

    private Response noticeDetail(String token, long noticeId) {
        return asToken(token).get(NOTICE_PATH + "/" + noticeId);
    }

    private void assertNoticeUnavailable(Response response) {
        Assertions.assertEquals(200, response.statusCode());
        Assertions.assertNotNull(response.jsonPath().getString("code"));
        Assertions.assertNotEquals("0", response.jsonPath().getString("code"));
        Assertions.assertNull(response.jsonPath().get("data"), "公告越权响应不得返回 data");
        Assertions.assertTrue(response.jsonPath().getString("msg").contains("公告不存在或无权限访问"),
            "公告越权响应应统一为不可用: " + sanitize(response.getBody().asString()));
    }

    private List<Long> noticePageIds(String token, String titlePrefix) {
        Response response = asToken(token).queryParam("page", 1)
            .queryParam("size", 100)
            .queryParam("title", titlePrefix)
            .get(NOTICE_PATH);
        assertBizOk(response);
        return response.jsonPath().getList("data.list.id", Long.class);
    }

    private List<Long> noticeUnreadIds(String token, String method) {
        Response response = asToken(token).get(NOTICE_PATH + "/unread/" + method);
        assertBizOk(response);
        return response.jsonPath().getList("data", Long.class);
    }
}

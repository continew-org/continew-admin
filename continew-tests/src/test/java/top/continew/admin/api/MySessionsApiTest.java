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

import io.restassured.response.Response;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.util.List;
import java.util.Map;

/**
 * C-107 个人登录设备自助管理（未登录拒绝 + 归属复查 + 下线边界）。
 *
 * <p>
 * 个人会话端点只要登录不需要权限码，但归属复查与「不下线当前会话」的边界只能在真实
 * 会话存储上验证：同一用户双端登录后，单端下线只影响目标会话，「下线其他设备」保
 * 留当前会话并按数量回报，被下线一端随后的请求被会话校验拒绝。
 * </p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class MySessionsApiTest extends L3FixtureSupport {

    /**
     * 个人会话端点。
     */
    private static final String MY_SESSIONS_PATH = "/auth/sessions";

    /**
     * 主流程：未登录 401 → 双端列表与当前标记 → 越界拒绝 → 单端下线 → 其他设备清场。
     */
    @Test
    void mySessionsManageOwnDevicesWithoutLeakage() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_msess_" + timestamp;
        String roleName = "qa_msess_role_" + timestamp;
        String username = "qa_msess_user_" + timestamp;
        String password = "QaMsess" + timestamp;
        Long roleId = null;
        Long userId = null;
        String firstToken = null;
        String secondToken = null;
        Map<String, String> firstCookies = Map.of();
        Map<String, String> secondCookies = Map.of();
        try {
            // 步骤 1：三个端点未登录一律 401，不要求登录态的自助接口不存在
            Response anonymousList = given().get(MY_SESSIONS_PATH);
            Assertions.assertEquals(401, anonymousList.statusCode(),
                "C-107 步骤 1：未登录查询应 401，响应体：" + sanitize(anonymousList
                    .getBody().asString()));
            Assertions.assertEquals(401, given().delete(MY_SESSIONS_PATH + "/some-session")
                .statusCode(), "C-107 步骤 1：未登录下线应 401");
            Assertions.assertEquals(401, given().delete(MY_SESSIONS_PATH + "/others")
                .statusCode(), "C-107 步骤 1：未登录清场应 401");

            // 数据准备：零权限角色，验证端点只依赖登录态而不是权限码
            roleId = createRole(roleName, roleCode);
            userId = createUser(username, "qa_msess_user", password, List.of(roleId));

            // 步骤 2：同一用户双端登录（初始数据 PC 客户端默认允许并发）
            firstToken = login(username, password);
            firstCookies = getLoginCookies();
            secondToken = login(username, password);
            secondCookies = getLoginCookies();
            Response info = userInfo(secondToken);
            assertBizOk(info);
            Assertions.assertEquals(List.of(), permissionsOf(info),
                "C-107 数据准备：零权限角色的用户不应持有任何权限码");
            String firstSessionId = resolveSessionId(firstToken);
            String secondSessionId = resolveSessionId(secondToken);

            // 步骤 3：列表只含本人会话，按登录时间倒序且正确标记当前会话
            Response listed = asToken(secondToken).get(MY_SESSIONS_PATH);
            assertBizOk(listed);
            List<Map<String, Object>> sessions = listed.jsonPath().getList("data");
            // 新建用户只在步骤 2 登录过两次：列表恰为这两次会话且按登录时间倒序，漏掉或混入他人会话都会失败
            Assertions.assertEquals(List.of(secondSessionId, firstSessionId), sessions.stream()
                .map(session -> session.get("sessionId"))
                .toList(), "C-107 步骤 3：列表应恰为本人两次登录的会话，最新在前");
            Assertions.assertEquals(Boolean.TRUE, sessions.get(0).get("current"),
                "C-107 步骤 3：首位应为当前会话");
            Assertions.assertEquals(Boolean.FALSE, sessions.get(1).get("current"),
                "C-107 步骤 3：前一端不应标记为当前会话");
            for (Map<String, Object> session : sessions) {
                Assertions.assertNull(session.get("username"),
                    "C-107 步骤 3：个人会话响应不得泄露用户名字段");
                Assertions.assertNull(session.get("tenantId"),
                    "C-107 步骤 3：个人会话响应不得泄露租户字段");
            }

            // 步骤 4：越界拒绝——当前会话不可下线，缺失会话按不存在处理且不影响既有会话
            Response selfRevoke = asToken(secondToken).delete(MY_SESSIONS_PATH + "/"
                + secondSessionId);
            Assertions.assertEquals(200, selfRevoke.statusCode(),
                "C-107 步骤 4：业务拒绝保持 HTTP 200");
            Assertions.assertEquals("不能下线当前设备", selfRevoke.jsonPath().getString("msg"),
                "C-107 步骤 4：下线当前会话应被明确拒绝");
            Response missing = asToken(secondToken).delete(MY_SESSIONS_PATH
                + "/nonexistent-session");
            Assertions.assertEquals(200, missing.statusCode(),
                "C-107 步骤 4：缺失会话的业务拒绝保持 HTTP 200");
            Assertions.assertEquals("登录会话不存在", missing.jsonPath().getString("msg"),
                "C-107 步骤 4：缺失会话应按不存在处理");
            Response stillTwo = asToken(secondToken).get(MY_SESSIONS_PATH);
            Assertions.assertTrue(stillTwo.jsonPath().getList("data").size() >= 2,
                "C-107 步骤 4：越界拒绝不得误伤既有会话");

            // 步骤 5：单端下线后目标会话立即失效，其余会话不受影响
            Response revokeOne = asToken(secondToken).delete(MY_SESSIONS_PATH + "/"
                + firstSessionId);
            assertBizOk(revokeOne);
            Response revokedAccess = asToken(firstToken).get(MY_SESSIONS_PATH);
            Assertions.assertEquals(401, revokedAccess.statusCode(),
                "C-107 步骤 5：被下线一端随后请求应 401，响应体：" + sanitize(revokedAccess
                    .getBody().asString()));

            // 步骤 6：下线其他设备清场。当前会话永不被清场，存量会话数无法归一，
            // 故数量断言按「清场前列表长度 - 1」推导，再验证清场后只剩当前会话。
            firstToken = login(username, password);
            firstCookies = getLoginCookies();
            secondToken = login(username, password);
            secondCookies = getLoginCookies();
            int beforeRevoke = asToken(secondToken).get(MY_SESSIONS_PATH).jsonPath()
                .getList("data").size();
            Response revokeOthers = asToken(secondToken).delete(MY_SESSIONS_PATH + "/others");
            assertBizOk(revokeOthers);
            Assertions.assertEquals(beforeRevoke - 1, revokeOthers.jsonPath().getInt("data"),
                "C-107 步骤 6：清场数量应为除当前会话外的全部会话");
            Assertions.assertTrue(revokeOthers.jsonPath().getInt("data") >= 1,
                "C-107 步骤 6：至少应清掉刚登录的前一端");
            List<Map<String, Object>> remaining = asToken(secondToken).get(MY_SESSIONS_PATH)
                .jsonPath().getList("data");
            Assertions.assertEquals(1, remaining.size(), "C-107 步骤 6：清场后只剩当前会话");
            Assertions.assertEquals(resolveSessionId(secondToken), remaining.get(0)
                .get("sessionId"), "C-107 步骤 6：保留的必须是当前会话");
            Assertions.assertEquals(401, asToken(firstToken).get(MY_SESSIONS_PATH).statusCode(),
                "C-107 步骤 6：被清场的一端随后请求应 401");
        } finally {
            if (firstToken != null) {
                logoutQuietly(firstToken, firstCookies);
            }
            if (secondToken != null) {
                logoutQuietly(secondToken, secondCookies);
            }
            cleanupPlatformSide();
            if (userId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(userId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    /**
     * 清理前统一切回平台侧并重登超管。
     */
    private void cleanupPlatformSide() {
        useTenant(DEFAULT_TENANT_ID);
        try {
            loginAsDefaultAdmin();
        } catch (Exception e) {
            log.warn("L3 清理前重登超管失败，后续清理可能因无权限跳过：{}", e.getMessage());
        }
    }
}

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
 * 多端登录：客户端级顶人范围与客户端访问边界。
 *
 * <p>
 * 同一用户分别在多个自建客户端登录。顶人范围与 Refresh Session 的并发策略在登录时直接读库，
 * 立即生效；访问边界由 ClientPolicyCache 快照提供，新建客户端要等下一次快照重载
 * （TTL 60 秒）后才可见。保存客户端会撤销该客户端的全部会话，所以客户端都在登录前建好。
 * </p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class MultiClientLoginApiTest extends L3FixtureSupport {

    private static final String SESSIONS_PATH = "/auth/sessions";

    private static final String CLIENT_ID_HEADER = "X-Client-Id";

    private static final String BINDING_MISMATCH_MSG = "请求头中的客户端标识与登录凭证不一致，请重新登录";

    private static final String PATH_FORBIDDEN_MSG = "该客户端无权访问此接口";

    private static final String IP_FORBIDDEN_MSG = "当前来源 IP 不在该客户端允许的范围内";

    private static final String REPLACED_MSG = "您的账号已在其他设备登录，请重新登录";

    /**
     * 非并发 + CURR_CLIENT_ID：同一客户端的新登录挤掉旧登录，同类型的另一客户端不受影响，
     * 登录设备列表只剩两个客户端各自的最新会话。
     */
    @Test
    void currentClientIdReplacementOnlyAffectsSameClient() {
        long timestamp = System.currentTimeMillis();
        String username = "qa_mc_user_" + timestamp;
        String password = "QaMc" + timestamp;
        Long roleId = null;
        Long userId = null;
        Long clientARowId = null;
        Long clientBRowId = null;
        String tokenA1 = null;
        String tokenA2 = null;
        String tokenB = null;
        try {
            roleId = createRole("qa_mc_role_" + timestamp, "qa_mc_" + timestamp);
            userId = createUser(username, "qa_mc_user", password, List.of(roleId));
            Map<String, Object> exclusive = Map.of("isConcurrent", false, "replacedRange",
                "CURR_CLIENT_ID");
            clientARowId = createClient("qa_mc_a_" + timestamp, exclusive);
            clientBRowId = createClient("qa_mc_b_" + timestamp, exclusive);
            String clientA = readClientId(clientARowId);
            String clientB = readClientId(clientBRowId);

            tokenA1 = login(username, password, clientA);
            tokenB = login(username, password, clientB);
            tokenA2 = login(username, password, clientA);

            assertRejected(userInfo(tokenA1), 401, REPLACED_MSG, "同一客户端的新登录应挤掉旧登录");
            assertOwner(userInfo(tokenB), userId, username, "同类型的另一客户端不应被挤掉");
            assertOwner(userInfo(tokenA2), userId, username, "新登录应可用");

            Response sessions = asToken(tokenA2).get(SESSIONS_PATH);
            List<Map<String, Object>> rows = assertBizOk(sessions, "data");
            Assertions.assertEquals(2, rows.size(),
                "登录设备应只含两个有效会话，响应体：" + sanitize(sessions.getBody().asString()));
            Assertions.assertEquals(clientA, findSession(rows, resolveSessionId(tokenA2))
                .get("clientId"));
            Assertions.assertEquals(clientB, findSession(rows, resolveSessionId(tokenB))
                .get("clientId"));
        } finally {
            logoutIfPresent(tokenA2, Map.of());
            logoutIfPresent(tokenB, Map.of());
            logoutIfPresent(tokenA1, Map.of());
            reloginDefaultAdmin();
            deleteIfPresent(USER_PATH, userId);
            deleteIfPresent(ROLE_PATH, roleId);
            deleteIfPresent(CLIENT_PATH, clientARowId);
            deleteIfPresent(CLIENT_PATH, clientBRowId);
        }
    }

    /**
     * 访问边界按令牌自身的客户端判定：同一用户在受限客户端被拒绝的接口，在默认客户端照常可用。
     */
    @Test
    void clientBoundaryFollowsTokenOwnClient() {
        long timestamp = System.currentTimeMillis();
        String username = "qa_mcb_user_" + timestamp;
        String password = "QaMcb" + timestamp;
        Long roleId = null;
        Long userId = null;
        Long denyRowId = null;
        Long ipRowId = null;
        String denyToken = null;
        String ipToken = null;
        String pcToken = null;
        Map<String, String> pcCookies = Map.of();
        try {
            roleId = createRole("qa_mcb_role_" + timestamp, "qa_mcb_" + timestamp);
            updateRolePermission(roleId,
                List.of(MENU_ID_MONITOR_LOG_DIR, MENU_ID_MONITOR_LOG_LIST));
            userId = createUser(username, "qa_mcb_user", password, List.of(roleId));
            denyRowId = createClient("qa_mcb_deny_" + timestamp, Map.of("denyPath",
                List.of(LOG_PATH + "/**"), "strictClientBinding", true));
            // TEST-NET-1 地址，测试实例收到的来源地址不可能命中
            ipRowId = createClient("qa_mcb_ip_" + timestamp, Map.of("ipWhitelist",
                List.of("192.0.2.1")));
            String denyClient = readClientId(denyRowId);
            String ipClient = readClientId(ipRowId);
            sleepSeconds(IDLE_WAIT_SECONDS);

            denyToken = login(username, password, denyClient);
            ipToken = login(username, password, ipClient);
            pcToken = login(username, password);
            pcCookies = getLoginCookies();

            assertOwner(asToken(denyToken).header(CLIENT_ID_HEADER, denyClient)
                .get(USER_INFO_PATH), userId, username, "请求头与令牌客户端一致时放行");
            assertRejected(asToken(denyToken).get(USER_INFO_PATH), 401, BINDING_MISMATCH_MSG,
                "开启请求头绑定后缺少 X-Client-Id 应拒绝");
            assertRejected(asToken(denyToken).header(CLIENT_ID_HEADER, CLIENT_ID)
                .get(USER_INFO_PATH), 401, BINDING_MISMATCH_MSG, "X-Client-Id 与令牌客户端不一致应拒绝");
            // 同一用户在默认客户端能访问日志列表（见末尾 pcAllowed），这里的拒绝只来自客户端边界
            assertRejected(asToken(denyToken).header(CLIENT_ID_HEADER, denyClient)
                .get(LOG_PATH + "?page=1&size=10"), 403, PATH_FORBIDDEN_MSG, "命中拒绝路径应拒绝");
            assertRejected(asToken(ipToken).get(USER_INFO_PATH), 403, IP_FORBIDDEN_MSG,
                "来源 IP 不在白名单应拒绝");
            // 白名单客户端未开启请求头绑定：请求头冒充不受限的默认客户端，边界仍按令牌声明判定
            assertRejected(asToken(ipToken).header(CLIENT_ID_HEADER, CLIENT_ID)
                .get(USER_INFO_PATH), 403, IP_FORBIDDEN_MSG, "请求头声明其他客户端不能改变访问边界");

            Response pcAllowed = asToken(pcToken).get(LOG_PATH + "?page=1&size=10");
            assertBizOk(pcAllowed);
        } finally {
            logoutIfPresent(denyToken, Map.of());
            logoutIfPresent(ipToken, Map.of());
            logoutIfPresent(pcToken, pcCookies);
            reloginDefaultAdmin();
            deleteIfPresent(USER_PATH, userId);
            deleteIfPresent(ROLE_PATH, roleId);
            deleteIfPresent(CLIENT_PATH, denyRowId);
            deleteIfPresent(CLIENT_PATH, ipRowId);
        }
    }

    private Map<String, Object> findSession(List<Map<String, Object>> rows, String sessionId) {
        return rows.stream()
            .filter(row -> sessionId.equals(row.get("sessionId")))
            .findFirst()
            .orElseGet(() -> Assertions.fail("登录设备缺少会话 [" + sessionId + "]：" + rows));
    }

    private void assertRejected(Response response, int status, String msg, String stage) {
        String body = sanitize(response.getBody().asString());
        Assertions.assertEquals(status, response.statusCode(), stage + "，响应体：" + body);
        Assertions.assertEquals(msg, response.jsonPath().getString("msg"), stage + "，响应体：" + body);
    }

    private void logoutIfPresent(String token, Map<String, String> cookies) {
        if (token != null) {
            logoutQuietly(token, cookies);
        }
    }

    /**
     * 清理前重登超管：登录测试用户会替换基座缓存的令牌，删除自建资源需要超管身份。
     */
    private void reloginDefaultAdmin() {
        try {
            loginAsDefaultAdmin();
        } catch (Exception e) {
            log.warn("L3 清理前重登超管失败，后续清理可能因无权限跳过：{}", e.getMessage());
        }
    }

    private void deleteIfPresent(String path, Long id) {
        if (id != null) {
            deleteQuietly(path, Map.of("ids", List.of(id)));
        }
    }
}

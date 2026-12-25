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

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 跨实例在线撤权与上下文隔离验收。
 *
 * <p>
 * 两个应用实例共享 MySQL/Redis 但各自持有本机 L1 缓存。用户只在第一实例登录一次，
 * 先在第二实例预热角色路由缓存，撤权后在第二实例直接使用原 token 请求：角色权限撤销应
 * 立即按新边界拒绝（403）且路由不再返回已撤销菜单，用户会话撤销后原 token 立即失效
 * （401）；撤权前后在两个实例交替自读均保持各自属主，不共用或污染上下文。不重新登录，
 * 也不在撤权后先请求第一实例做缓存热身。业务请求显式指定目标实例，所有断言响应都核对
 * {@code X-Instance-Id}，确认请求确实落在预期实例。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class TwoInstanceRevocationApiTest extends L3FixtureSupport {

    /**
     * 主流程：正向授权锚点（第二实例）→ 角色权限撤销后第二实例原 token 403 → 重新授权预热后
     * 再次撤销，路由在第二实例的首个撤权后请求直接为空 → 会话撤销后两实例原 token 401，
     * 且管理员上下文在两个实例均保持自身身份。
     */
    @Test
    void revocationAndContextBoundariesHoldAcrossInstancesWithoutRelogin() {
        String firstBaseUrl = normalizeBaseUrl(BASE_URL);
        String secondBaseUrl = normalizeBaseUrl(SECOND_BASE_URL);
        assertDistinctBaseUrls(firstBaseUrl, secondBaseUrl);
        String firstInstanceId = instanceId(firstBaseUrl);
        String secondInstanceId = instanceId(secondBaseUrl);
        assertDistinctInstances(firstInstanceId, secondInstanceId);

        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_two_" + timestamp;
        String roleName = "qa_two_role_" + timestamp;
        String username = "qa_two_user_" + timestamp;
        String password = "QaTwo" + timestamp;
        Long roleId = null;
        Long userId = null;
        String bToken = null;
        Map<String, String> bCookies = Map.of();
        String aToken = null;
        try {
            roleId = createRole(roleName, roleCode);
            userId = createUser(username, "qa_two_user", password, List.of(roleId));

            bToken = login(username, password);
            bCookies = getLoginCookies();
            aToken = loginAsDefaultAdmin();
            Long aId = userInfo(aToken).jsonPath().getLong("data.id");

            // 正向锚点：授权后第二实例首次接收该令牌即按新权限放行，并验证两实例上下文不串用
            updateRolePermission(roleId,
                List.of(2000L, MENU_ID_MONITOR_LOG_DIR, MENU_ID_MONITOR_LOG_LIST));
            assertGrantedOnSecond(secondBaseUrl, secondInstanceId, bToken, "授权后");
            assertContextIsolationOn(secondBaseUrl, firstInstanceId, secondInstanceId, aToken,
                bToken, aId, userId, username, "授权后");

            // 撤销角色权限：不重登、不回第一实例热身，原 token 直接在第二实例被新边界拒绝
            updateRolePermission(roleId, List.of());
            Response revokedPermissionOnSecond =
                asTokenOn(secondBaseUrl, bToken, DEFAULT_TENANT_ID).get(LOG_PATH);
            assertForbiddenOn(revokedPermissionOnSecond, secondInstanceId,
                "角色权限撤销后第二实例业务码应为 403");
            assertContextIsolationOn(secondBaseUrl, firstInstanceId, secondInstanceId, aToken,
                bToken, aId, userId, username, "权限撤销后");

            // 重新授权并在第二实例预热路由缓存，随后再次撤销：该撤权后的路由请求是第二实例
            // 首个撤权后请求，不回第一实例热身、不轮询重试，必须直接返回空菜单
            updateRolePermission(roleId,
                List.of(2000L, MENU_ID_MONITOR_LOG_DIR, MENU_ID_MONITOR_LOG_LIST));
            assertRouteContains(secondBaseUrl, secondInstanceId, bToken, "重新授权并预热后");
            updateRolePermission(roleId, List.of());
            assertRouteRevokedOnSecond(secondBaseUrl, secondInstanceId, bToken);

            // 重置密码撤销全部会话：原 token 在第二实例与第一实例均立即失效
            Map<String, Object> resetBody =
                Map.of("newPassword", encryptByRsa("QaNew" + timestamp));
            Response resetResp = givenAuth().contentType(ContentType.JSON)
                .body(resetBody)
                .patch(USER_PATH + "/" + userId + "/password");
            assertBizOkOn(resetResp, firstInstanceId, "重置密码");
            assertUnauthorizedOn(
                asTokenOn(secondBaseUrl, bToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
                secondInstanceId, "第二实例");
            assertUnauthorizedOn(asToken(bToken).get(USER_INFO_PATH), firstInstanceId, "第一实例");

            // 撤销 B 后，管理员在两个实例的上下文仍归属自身，不与已撤销用户串用
            assertAdminContextIsolationOn(secondBaseUrl, firstInstanceId, secondInstanceId, aToken,
                aId, "会话撤销后");
        } finally {
            if (bToken != null) {
                logoutQuietly(bToken, bCookies);
            }
            cleanupPlatformSide(aToken != null);
            if (userId != null) {
                deleteIgnoringFailure(USER_PATH, Map.of("ids", List.of(userId)));
            }
            if (roleId != null) {
                deleteIgnoringFailure(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    private void assertDistinctBaseUrls(String firstBaseUrl, String secondBaseUrl) {
        Assertions.assertFalse(firstBaseUrl.isBlank(), "第一实例地址不能为空");
        Assertions.assertFalse(secondBaseUrl.isBlank(),
            "第二实例地址未配置，请显式设置 API_BASE_URL_2 或通过 scripts/test/api-smoke.sh 运行");
        Assertions.assertNotEquals(canonicalBaseUrl(firstBaseUrl),
            canonicalBaseUrl(secondBaseUrl), "第一实例与第二实例地址不能相同，两个地址必须指向不同应用实例");
    }

    private void assertDistinctInstances(String firstInstanceId, String secondInstanceId) {
        Assertions.assertFalse(firstInstanceId.isBlank(),
            "第一实例未返回 X-Instance-Id，无法确认目标为应用实例");
        Assertions.assertFalse(secondInstanceId.isBlank(),
            "第二实例未返回 X-Instance-Id，无法确认目标为应用实例");
        Assertions.assertNotEquals(firstInstanceId, secondInstanceId,
            "第一实例与第二实例实际为同一应用实例，请检查端口映射与地址配置");
    }

    private void assertGrantedOnSecond(String secondBaseUrl,
        String secondInstanceId,
        String token,
        String stage) {
        Response logResp = asTokenOn(secondBaseUrl, token, DEFAULT_TENANT_ID)
            .get(LOG_PATH + "?page=1&size=10");
        assertBizOkOn(logResp, secondInstanceId, stage + "第二实例监控日志访问");
        assertRouteContains(secondBaseUrl, secondInstanceId, token, stage);
    }

    private void assertRouteContains(String secondBaseUrl,
        String secondInstanceId,
        String token,
        String stage) {
        Response routeResp = asTokenOn(secondBaseUrl, token, DEFAULT_TENANT_ID)
            .get(USER_ROUTE_PATH);
        assertBizOkOn(routeResp, secondInstanceId, stage + "第二实例路由");
        Assertions.assertTrue(routePaths(routeResp).contains("/monitor/log"),
            stage + "第二实例路由应包含已授予的监控日志菜单");
    }

    private void assertRouteRevokedOnSecond(String secondBaseUrl,
        String secondInstanceId,
        String token) {
        Response routeResp = asTokenOn(secondBaseUrl, token, DEFAULT_TENANT_ID)
            .get(USER_ROUTE_PATH);
        assertBizOkOn(routeResp, secondInstanceId, "角色权限撤销后第二实例路由");
        Assertions.assertEquals(List.of(), routeResp.jsonPath().getList("data"),
            "角色权限撤销后第二实例首个撤权后路由请求应直接返回空菜单，响应体：" + sanitize(routeResp
                .getBody().asString()));
        Assertions.assertFalse(routePaths(routeResp).contains("/monitor/log"),
            "角色权限撤销后第二实例路由不应再返回已撤销菜单");
    }

    private void assertContextIsolationOn(String secondBaseUrl,
        String firstInstanceId,
        String secondInstanceId,
        String aToken,
        String bToken,
        Long aId,
        Long userId,
        String username,
        String stage) {
        assertOwnerOn(userInfo(bToken), firstInstanceId, userId, username,
            stage + "第一实例 B 自读");
        assertOwnerOn(asTokenOn(secondBaseUrl, bToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
            secondInstanceId, userId, username, stage + "第二实例 B 自读");
        assertOwnerOn(userInfo(aToken), firstInstanceId, aId, USERNAME,
            stage + "第一实例 A 自读");
        assertOwnerOn(asTokenOn(secondBaseUrl, aToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
            secondInstanceId, aId, USERNAME, stage + "第二实例 A 自读");
    }

    private void assertAdminContextIsolationOn(String secondBaseUrl,
        String firstInstanceId,
        String secondInstanceId,
        String aToken,
        Long aId,
        String stage) {
        assertOwnerOn(userInfo(aToken), firstInstanceId, aId, USERNAME, stage + "第一实例 A 自读");
        assertOwnerOn(asTokenOn(secondBaseUrl, aToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
            secondInstanceId, aId, USERNAME, stage + "第二实例 A 自读");
    }

    private void assertOwnerOn(Response response,
        String expectedInstanceId,
        Long expectedId,
        String expectedUsername,
        String stage) {
        assertInstanceHeader(response, expectedInstanceId, stage);
        assertOwner(response, expectedId, expectedUsername, stage);
    }

    private void assertBizOkOn(Response response, String expectedInstanceId, String stage) {
        assertInstanceHeader(response, expectedInstanceId, stage);
        assertBizOk(response);
    }

    private void assertForbiddenOn(Response response,
        String expectedInstanceId,
        String codeMessage) {
        assertInstanceHeader(response, expectedInstanceId, codeMessage);
        Assertions.assertEquals(403, response.statusCode(),
            "角色权限撤销后第二实例应拒绝原 token 越权访问，响应体：" + sanitize(response.getBody()
                .asString()));
        Assertions.assertEquals("403", response.jsonPath().getString("code"), codeMessage);
    }

    private void assertUnauthorizedOn(Response response,
        String expectedInstanceId,
        String instanceLabel) {
        assertInstanceHeader(response, expectedInstanceId, "会话撤销后" + instanceLabel);
        Assertions.assertEquals(401, response.statusCode(),
            "会话撤销后" + instanceLabel + "原 token 应立即 401，响应体：" + sanitize(response
                .getBody().asString()));
        Assertions.assertEquals("401", response.jsonPath().getString("code"),
            "会话撤销后" + instanceLabel + "业务码应为 401");
    }

    private void assertInstanceHeader(Response response,
        String expectedInstanceId,
        String stage) {
        String actual = response.getHeader("X-Instance-Id");
        String normalized = actual == null ? "" : actual.trim();
        Assertions.assertEquals(expectedInstanceId, normalized,
            stage + "：响应未来自预期实例（期望 " + expectedInstanceId + "），响应体：" + sanitize(response
                .getBody().asString()));
    }

    private static String normalizeBaseUrl(String raw) {
        String value = raw == null ? "" : raw.trim();
        while (value.endsWith("/")) {
            value = value.substring(0, value.length() - 1);
        }
        return value;
    }

    private static String canonicalBaseUrl(String normalized) {
        if (normalized.isBlank()) {
            return "";
        }
        try {
            URI uri = URI.create(normalized);
            String scheme =
                uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
            String host = uri.getHost();
            if (host == null) {
                return normalized;
            }
            host = host.toLowerCase(Locale.ROOT);
            if ("localhost".equals(host) || "127.0.0.1".equals(host) || "::1".equals(host)
                || "[::1]".equals(host)) {
                host = "127.0.0.1";
            }
            int port = uri.getPort();
            int defaultPort = "https".equals(scheme) ? 443 : 80;
            if (port == -1) {
                port = defaultPort;
            }
            String path = uri.getPath() == null ? "" : uri.getPath();
            while (path.endsWith("/")) {
                path = path.substring(0, path.length() - 1);
            }
            boolean explicitDefaultPort =
                ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
            return scheme + "://" + host + (explicitDefaultPort ? "" : ":" + port) + path;
        } catch (IllegalArgumentException e) {
            return normalized;
        }
    }

    private String instanceId(String baseUrl) {
        Response response = givenAt(baseUrl).get("/");
        Assertions.assertEquals(200, response.statusCode(),
            "实例探测请求失败，地址：" + baseUrl + "，HTTP " + response.statusCode() + "，响应体：" + sanitize(
                response.getBody().asString()));
        assertBizOk(response);
        String instanceId = response.getHeader("X-Instance-Id");
        Assertions.assertFalse(instanceId == null || instanceId.isBlank(),
            "实例探测响应未返回 X-Instance-Id，地址：" + baseUrl + "，响应体：" + sanitize(response
                .getBody().asString()));
        return instanceId.trim();
    }

    private List<String> routePaths(Response response) {
        List<String> paths = new ArrayList<>();
        List<Map<String, Object>> roots = response.jsonPath().getList("data");
        collectRoutePaths(roots, paths);
        return paths;
    }

    @SuppressWarnings("unchecked")
    private void collectRoutePaths(List<Map<String, Object>> nodes, List<String> paths) {
        if (nodes == null) {
            return;
        }
        for (Map<String, Object> node : nodes) {
            Object path = node.get("path");
            if (path != null) {
                paths.add(path.toString());
            }
            Object children = node.get("children");
            if (children instanceof List<?> list) {
                collectRoutePaths((List<Map<String, Object>>) list, paths);
            }
        }
    }

    private void deleteIgnoringFailure(String path, Object body) {
        try {
            deleteQuietly(path, body);
        } catch (AssertionError e) {
            log.warn("L3 清理删除失败（忽略）：{}，原因：{}", path, e.getMessage());
        }
    }

    private void cleanupPlatformSide(boolean adminLoggedIn) {
        useTenant(DEFAULT_TENANT_ID);
        if (adminLoggedIn) {
            return;
        }
        try {
            loginAsDefaultAdmin();
        } catch (Exception | AssertionError e) {
            log.warn("L3 清理前重登超管失败，后续清理可能因无权限跳过：{}", e.getMessage());
        }
    }
}

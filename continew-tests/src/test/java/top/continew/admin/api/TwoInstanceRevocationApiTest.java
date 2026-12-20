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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 跨实例在线撤权与上下文隔离验收。
 *
 * <p>
 * 两个应用实例共享 MySQL/Redis 但各自持有本机 L1 缓存。用户只在第一实例登录一次，
 * 先在第二实例预热角色路由缓存，撤权后在第二实例直接使用原 token 请求：角色权限撤销应
 * 立即按新边界拒绝（403）且路由不再返回已撤销菜单，用户会话撤销后原 token 立即失效
 * （401）；撤权前后在两个实例交替自读均保持各自属主，不共用或污染上下文。不重新登录，
 * 也不在撤权后先请求第一实例做缓存热身。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class TwoInstanceRevocationApiTest extends L3FixtureSupport {

    /**
     * 主流程：正向授权锚点（第二实例）→ 角色权限撤销后第二实例原 token 403 → 用户会话撤销后
     * 第二实例原 token 401，且管理员上下文在两个实例均保持自身身份。
     */
    @Test
    void revocationAndContextBoundariesHoldAcrossInstancesWithoutRelogin() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_two_" + timestamp;
        String roleName = "qa_two_role_" + timestamp;
        String username = "qa_two_user_" + timestamp;
        String password = "QaTwo" + timestamp;
        Long roleId = null;
        Long userId = null;
        String bToken = null;
        Map<String, String> bCookies = Map.of();
        try {
            roleId = createRole(roleName, roleCode);
            userId = createUser(username, "qa_two_user", password, List.of(roleId));

            bToken = login(username, password);
            bCookies = getLoginCookies();
            String aToken = loginAsDefaultAdmin();
            Long aId = userInfo(aToken).jsonPath().getLong("data.id");

            // 正向锚点：授权后第二实例首次接收该令牌即按新权限放行，并验证两实例上下文不串用
            updateRolePermission(roleId,
                List.of(2000L, MENU_ID_MONITOR_LOG_DIR, MENU_ID_MONITOR_LOG_LIST));
            Response grantedOnSecond = asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID)
                .get(LOG_PATH + "?page=1&size=10");
            assertBizOk(grantedOnSecond);
            Response routeBeforeRevoke =
                asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID).get(USER_ROUTE_PATH);
            assertBizOk(routeBeforeRevoke);
            Assertions.assertTrue(routePaths(routeBeforeRevoke).contains("/monitor/log"),
                "授权后第二实例路由应包含已授予的监控日志菜单");
            assertOwner(asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
                userId, username, "授权后第二实例 B 自读");
            assertOwner(asTokenOn(SECOND_BASE_URL, aToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
                aId, "admin", "授权后第二实例 A 自读");

            // 撤销角色权限：不重登、不回第一实例热身，原 token 直接在第二实例被新边界拒绝
            updateRolePermission(roleId, List.of());
            Response revokedPermissionOnSecond =
                asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID).get(LOG_PATH);
            Assertions.assertEquals(403, revokedPermissionOnSecond.statusCode(),
                "角色权限撤销后第二实例应拒绝原 token 越权访问，响应体：" + sanitize(
                    revokedPermissionOnSecond.getBody().asString()));
            Assertions.assertEquals("403",
                revokedPermissionOnSecond.jsonPath().getString("code"),
                "角色权限撤销后第二实例业务码应为 403");
            assertOwner(asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
                userId, username, "权限撤销后第二实例 B 仍可自读");
            String revokedToken = bToken;
            awaitConsistency(() -> {
                Response routeAfterRevoke =
                    asTokenOn(SECOND_BASE_URL, revokedToken, DEFAULT_TENANT_ID)
                        .get(USER_ROUTE_PATH);
                assertBizOk(routeAfterRevoke);
                Assertions.assertFalse(routePaths(routeAfterRevoke).contains("/monitor/log"),
                    "角色权限撤销后第二实例角色路由缓存应已失效，不再返回已撤销菜单");
            });

            // 重置密码撤销全部会话：原 token 在第二实例与第一实例均立即失效
            Map<String, Object> resetBody =
                Map.of("newPassword", encryptByRsa("QaNew" + timestamp));
            Response resetResp = givenAuth().contentType(ContentType.JSON)
                .body(resetBody)
                .patch(USER_PATH + "/" + userId + "/password");
            assertBizOk(resetResp);

            Response revokedSessionOnSecond =
                asTokenOn(SECOND_BASE_URL, bToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH);
            Assertions.assertEquals(401, revokedSessionOnSecond.statusCode(),
                "会话撤销后第二实例原 token 应立即 401，响应体：" + sanitize(
                    revokedSessionOnSecond.getBody().asString()));
            Assertions.assertEquals("401", revokedSessionOnSecond.jsonPath().getString("code"),
                "会话撤销后第二实例业务码应为 401");

            Response revokedSessionOnFirst = asToken(bToken).get(USER_INFO_PATH);
            Assertions.assertEquals(401, revokedSessionOnFirst.statusCode(),
                "会话撤销后第一实例原 token 应立即 401，响应体：" + sanitize(
                    revokedSessionOnFirst.getBody().asString()));

            // 撤销 B 后，管理员在第二实例的上下文仍归属自身，不与已撤销用户串用
            assertOwner(asTokenOn(SECOND_BASE_URL, aToken, DEFAULT_TENANT_ID).get(USER_INFO_PATH),
                aId, "admin", "撤权后第二实例 A 自读");
        } finally {
            if (bToken != null) {
                logoutQuietly(bToken, bCookies);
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

    private void cleanupPlatformSide() {
        useTenant(DEFAULT_TENANT_ID);
        try {
            loginAsDefaultAdmin();
        } catch (Exception e) {
            log.warn("L3 清理前重登超管失败，后续清理可能因无权限跳过：{}", e.getMessage());
        }
    }
}

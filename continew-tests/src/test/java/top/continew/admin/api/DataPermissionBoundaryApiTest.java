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

import cn.dev33.satoken.secure.SaSecureUtil;
import cn.dev33.satoken.sign.template.SaSignTemplate;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;
import top.continew.admin.common.enums.DataScopeEnum;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 数据权限 HTTP 边界用例。
 *
 * <p>
 * 通过真实 HTTP 请求验证未认证、登录后会话上下文缺失、数据资源停用、字典入口、签名入口的
 * 拒绝与放行形态。每个否定用例都配套合法请求对照，并断言拒绝请求没有写入副作用。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class DataPermissionBoundaryApiTest extends L3FixtureSupport {

    private static final String APP_PATH = "/open/app";
    private static final long USER_RESOURCE_ID = 1L;
    private static final List<Long> USER_MENU_IDS = List.of(1000L, 1010L, 1011L);
    private static final String CONTEXT_MISSING_MSG = "用户上下文缺失或损坏";
    private static final String USER_PASSWORD = "QaData1" + System.nanoTime();
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);

    private final List<Long> createdRoleIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdAppIds = new ArrayList<>();

    @AfterEach
    void cleanUpCreatedData() {
        loginAsDefaultAdmin();
        createdAppIds.forEach(id -> deleteQuietly(APP_PATH, Map.of("ids", List.of(id))));
        createdUserIds.forEach(id -> deleteQuietly(USER_PATH, Map.of("ids", List.of(id))));
        createdRoleIds.forEach(id -> deleteQuietly(ROLE_PATH, Map.of("ids", List.of(id))));
    }

    @Test
    void unauthenticatedUserPageIsRejectedWithoutSideEffects() {
        long before = adminUserTotal();

        Response denied = given().get(USER_PATH + "?page=1&size=10");

        assertThatAuthRejected(denied);
        assertThat(adminUserTotal()).as("未认证请求不得改变用户总数").isEqualTo(before);
    }

    @Test
    void missingLoginSessionFailsClosedAndAdminControlSucceeds() {
        Long roleId = trackRole("qa_ctx_role_" + SUFFIX, "qa_ctx_" + SUFFIX);
        updateRolePermission(roleId, USER_MENU_IDS);
        Long userId = trackUser("qa_ctx_" + SUFFIX, "qa_ctx", USER_PASSWORD, List.of(roleId));
        long before = adminUserTotal();
        String token = login("qa_ctx_" + SUFFIX, USER_PASSWORD);

        removeUserFromSession(userId);
        Response denied = asToken(token).get(USER_PATH + "?page=1&size=10");

        Assertions.assertEquals(200, denied.statusCode(), "上下文缺失应以业务异常返回");
        Assertions.assertEquals("system.dataPermission.contextMissing", denied.jsonPath()
            .getString("code"), "上下文缺失应返回稳定的数据权限错误码");
        Assertions.assertTrue(denied.jsonPath().getString("msg").contains(CONTEXT_MISSING_MSG),
            "上下文缺失拒绝必须来自数据权限链路，实际消息：" + denied.jsonPath().getString("msg"));
        loginAsDefaultAdmin();
        Response adminControl = givenAuth().get(USER_PATH + "?page=1&size=10");
        assertBizOk(adminControl);
        assertThat(adminUserTotal()).as("上下文缺失拒绝不得改变用户总数").isEqualTo(before);
    }

    @Test
    void disabledDataResourceFailsClosedAndRecoversAfterRestore() {
        Long roleId = trackRole("qa_dis_role_" + SUFFIX, "qa_dis_" + SUFFIX);
        execMysql("UPDATE sys_role SET data_scope = " + DataScopeEnum.SELF.getValue()
            + " WHERE id = " + roleId);
        updateRolePermission(roleId, USER_MENU_IDS);
        Long userId = trackUser("qa_dis_" + SUFFIX, "qa_dis", USER_PASSWORD, List.of(roleId));
        execMysql("UPDATE sys_user SET create_user = " + userId + " WHERE id = " + userId);
        String token = login("qa_dis_" + SUFFIX, USER_PASSWORD);
        long before = adminUserTotal();
        int originalStatus = resourceStatus();
        execMysql("UPDATE sys_data_resource SET status = 2 WHERE id = " + USER_RESOURCE_ID);
        try {
            Response denied = asToken(token).get(USER_PATH + "?page=1&size=10");
            Assertions.assertEquals(200, denied.statusCode(), "资源停用应以业务异常返回");
            Assertions.assertEquals("500", denied.jsonPath().getString("code"),
                "数据资源停用后必须失败关闭");
            assertThat(denied.jsonPath().getString("msg")).contains("停用");
        } finally {
            execMysql("UPDATE sys_data_resource SET status = " + originalStatus + " WHERE id = "
                + USER_RESOURCE_ID);
        }
        Response allowed = asToken(token).get(USER_PATH + "?page=1&size=10");
        assertBizOk(allowed);
        assertThat(allowed.jsonPath().getList("data.list.id", Long.class))
            .as("SELF 范围只放行本人行")
            .containsExactly(userId);
        assertThat(adminUserTotal()).as("资源停用与恢复请求不得改变用户总数").isEqualTo(before);
    }

    @Test
    void dictEntrySkipsPermissionWhileUserPageStillRequiresIt() {
        Long roleId = trackRole("qa_dict_role_" + SUFFIX, "qa_dict_" + SUFFIX);
        trackUser("qa_dict_" + SUFFIX, "qa_dict", USER_PASSWORD, List.of(roleId));
        String token = login("qa_dict_" + SUFFIX, USER_PASSWORD);

        Response dict = asToken(token).get(USER_PATH + "/dict");
        assertBizOk(dict);
        Response page = asToken(token).get(USER_PATH + "?page=1&size=10");
        Assertions.assertEquals(403, page.statusCode(), "无列表权限仍需拒绝");
        Assertions.assertEquals("403", page.jsonPath().getString("code"), "无列表权限仍需拒绝");
    }

    @Test
    void signedOpenApiEntrySkipsLoginAndUnsignedRequestIsRejected() {
        Long appId = trackApp("qa_sign_" + SUFFIX);
        Response secret = givenAuth().get(APP_PATH + "/" + appId + "/secret");
        assertBizOk(secret);

        Response unsigned = given().get(APP_PATH + "?page=1&size=10");
        assertThatAuthRejected(unsigned);

        Map<String, String> params = signedParams(secret.jsonPath().getString("data.accessKey"),
            secret.jsonPath().getString("data.secretKey"));
        Response signed = given().queryParams(params).get(APP_PATH);
        assertBizOk(signed);

        Map<String, String> forged = signedParams(secret.jsonPath().getString("data.accessKey"),
            secret.jsonPath().getString("data.secretKey"));
        forged.put("sign", SaSecureUtil.md5("forged"));
        Response forgedSign = given().queryParams(forged).get(APP_PATH);
        Assertions.assertEquals(200, forgedSign.statusCode(), "伪造签名应以业务异常返回");
        Assertions.assertEquals("500", forgedSign.jsonPath().getString("code"),
            "sign 存在但签名错误时不得绕过开放接口签名校验");
        assertThat(forgedSign.jsonPath().getString("msg")).contains("签名");
    }

    @Test
    void expiredTimestampAndMissingNonceAreRejected() {
        Long appId = trackApp("qa_sign_ts_" + SUFFIX);
        Response secret = givenAuth().get(APP_PATH + "/" + appId + "/secret");
        assertBizOk(secret);
        String accessKey = secret.jsonPath().getString("data.accessKey");
        String secretKey = secret.jsonPath().getString("data.secretKey");

        Map<String, String> expired = signedParams(accessKey, secretKey,
            System.currentTimeMillis() - TimeUnit.DAYS.toMillis(1));
        Response expiredResponse = given().queryParams(expired).get(APP_PATH);
        Assertions.assertEquals("500", expiredResponse.jsonPath().getString("code"),
            "过期 timestamp 必须被签名校验拒绝");

        Map<String, String> missingNonce = signedParams(accessKey, secretKey);
        missingNonce.remove("nonce");
        Response missingNonceResponse = given().queryParams(missingNonce).get(APP_PATH);
        Assertions.assertEquals("open.sign.nonceRequired", missingNonceResponse.jsonPath()
            .getString("code"), "缺失 nonce 必须被签名校验拒绝");
        assertThat(missingNonceResponse.jsonPath().getString("msg")).contains("nonce");
    }

    private Long trackRole(String name, String code) {
        Long roleId = createRole(name, code);
        createdRoleIds.add(roleId);
        return roleId;
    }

    private Long trackUser(String username, String nickname, String password, List<Long> roleIds) {
        Long userId = createUser(username, nickname, password, roleIds);
        createdUserIds.add(userId);
        return userId;
    }

    private Long trackApp(String name) {
        Response created = givenAuth().contentType(ContentType.JSON)
            .body(Map.of("name", name))
            .post(APP_PATH);
        assertBizOk(created);
        Long appId = created.jsonPath().getLong("data.id");
        createdAppIds.add(appId);
        return appId;
    }

    private int resourceStatus() {
        return queryMysqlInt("SELECT status FROM sys_data_resource WHERE id = " + USER_RESOURCE_ID);
    }

    private long adminUserTotal() {
        Response response = givenAuth().get(USER_PATH + "?page=1&size=10");
        assertBizOk(response);
        return response.jsonPath().getLong("data.total");
    }

    private void assertThatAuthRejected(Response response) {
        Assertions.assertEquals(401, response.statusCode(), "未认证请求应返回 HTTP 401");
        Assertions.assertEquals("401", response.jsonPath().getString("code"), "未认证业务码应为 401");
    }

    private Map<String, String> signedParams(String accessKey, String secretKey) {
        return signedParams(accessKey, secretKey, System.currentTimeMillis());
    }

    private Map<String, String> signedParams(String accessKey, String secretKey, long timestamp) {
        Map<String, String> params = new HashMap<>();
        params.put("accessKey", accessKey);
        params.put(SaSignTemplate.timestamp, String.valueOf(timestamp));
        params.put(SaSignTemplate.nonce, UUID.randomUUID().toString().replace("-", ""));
        TreeMap<String, String> signSource = new TreeMap<>(params);
        signSource.put(SaSignTemplate.key, secretKey);
        String joined = new SaSignTemplate().joinParamsDictSort(signSource);
        params.put(SaSignTemplate.sign, SaSecureUtil.md5(joined));
        return params;
    }
}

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
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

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

    private static final String REDIS_CONTAINER = "continew-admin-test-redis-test-1";
    private static final String APP_PATH = "/open/app";
    private static final String USER_PASSWORD = "QaData1" + System.nanoTime();
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);

    @Test
    void unauthenticatedUserPageIsRejectedWithoutSideEffects() {
        long before = adminUserTotal();

        Response denied = given().get(USER_PATH + "?page=1&size=10");

        assertThatAuthRejected(denied);
        assertThat(adminUserTotal()).as("未认证请求不得改变用户总数").isEqualTo(before);
    }

    @Test
    void missingLoginSessionFailsClosedAndAdminControlSucceeds() {
        Long roleId = createRole("qa_ctx_role_" + SUFFIX, "qa_ctx_" + SUFFIX);
        updateRolePermission(roleId, List.of(1000L, 1010L, 1011L));
        Long userId = createUser("qa_ctx_" + SUFFIX, "qa_ctx", USER_PASSWORD, List.of(roleId));
        long before = adminUserTotal();
        String token = login("qa_ctx_" + SUFFIX, USER_PASSWORD);

        deleteLoginSession(userId);
        Response denied = asToken(token).get(USER_PATH + "?page=1&size=10");

        assertThat(denied.jsonPath().getString("code")).as("会话上下文缺失时不得放行数据权限查询")
            .isNotEqualTo("0");
        loginAsDefaultAdmin();
        Response adminControl = givenAuth().get(USER_PATH + "?page=1&size=10");
        assertBizOk(adminControl);
        assertThat(adminUserTotal()).as("上下文缺失拒绝不得改变用户总数").isEqualTo(before);
    }

    @Test
    void disabledDataResourceFailsClosedAndRecoversAfterRestore() {
        Long roleId = createRole("qa_dis_role_" + SUFFIX, "qa_dis_" + SUFFIX);
        execMysql("UPDATE sys_role SET data_scope = 4 WHERE id = " + roleId);
        updateRolePermission(roleId, List.of(1000L, 1010L, 1011L));
        Long userId = createUser("qa_dis_" + SUFFIX, "qa_dis", USER_PASSWORD,
            List.of(roleId));
        execMysql("UPDATE sys_user SET create_user = " + userId + " WHERE id = " + userId);
        String token = login("qa_dis_" + SUFFIX, USER_PASSWORD);
        long before = adminUserTotal();
        execMysql("UPDATE sys_data_resource SET status = 2 WHERE id = 1");
        try {
            Response denied = asToken(token).get(USER_PATH + "?page=1&size=10");
            assertThat(denied.jsonPath().getString("code")).as("数据资源停用后必须失败关闭")
                .isNotEqualTo("0");
            assertThat(denied.jsonPath().getString("msg")).contains("停用");
        } finally {
            execMysql("UPDATE sys_data_resource SET status = 1 WHERE id = 1");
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
        Long roleId = createRole("qa_dict_role_" + SUFFIX, "qa_dict_" + SUFFIX);
        createUser("qa_dict_" + SUFFIX, "qa_dict", USER_PASSWORD, List.of(roleId));
        String token = login("qa_dict_" + SUFFIX, USER_PASSWORD);

        Response dict = asToken(token).get(USER_PATH + "/dict");
        assertBizOk(dict);
        Response page = asToken(token).get(USER_PATH + "?page=1&size=10");
        Assertions.assertEquals(403, page.statusCode(), "无列表权限仍需拒绝");
        Assertions.assertEquals("403", page.jsonPath().getString("code"), "无列表权限仍需拒绝");
    }

    @Test
    void signedOpenApiEntrySkipsLoginAndUnsignedRequestIsRejected() {
        Response created = givenAuth().contentType(ContentType.JSON)
            .body(Map.of("name", "qa_sign_" + SUFFIX))
            .post(APP_PATH);
        assertBizOk(created);
        Long appId = created.jsonPath().getLong("data.id");
        Response secret = givenAuth().get(APP_PATH + "/" + appId + "/secret");
        assertBizOk(secret);

        Response unsigned = given().get(APP_PATH + "?page=1&size=10");
        assertThatAuthRejected(unsigned);

        Map<String, String> params = signedParams(secret.jsonPath().getString("data.accessKey"),
            secret.jsonPath().getString("data.secretKey"));
        Response signed = given().queryParams(params).get(APP_PATH);
        assertBizOk(signed);

        Map<String, String> forged = new HashMap<>(params);
        forged.put("sign", md5("forged"));
        Response forgedSign = given().queryParams(forged).get(APP_PATH);
        Assertions.assertNotEquals("0", forgedSign.jsonPath().getString("code"),
            "sign 存在但签名错误时不得绕过开放接口签名校验");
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
        Map<String, String> params = new HashMap<>();
        params.put("accessKey", accessKey);
        params.put("timestamp", String.valueOf(System.currentTimeMillis()));
        params.put("nonce", UUID.randomUUID().toString().replace("-", ""));
        TreeMap<String, String> signSource = new TreeMap<>(params);
        signSource.put("key", secretKey);
        String joined = signSource.entrySet()
            .stream()
            .map(entry -> entry.getKey() + "=" + entry.getValue())
            .reduce((left, right) -> left + "&" + right)
            .orElseThrow();
        params.put("sign", md5(joined));
        return params;
    }

    private String md5(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("MD5")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void deleteLoginSession(Long userId) {
        String shell = "REDISCLI_AUTH=\"$REDIS_PASSWORD\" redis-cli --scan --pattern "
            + "'*login:session*" + userId + "*' | xargs -r "
            + "sh -c 'REDISCLI_AUTH=\"$REDIS_PASSWORD\" redis-cli DEL \"$0\"'";
        ProcessBuilder builder =
            new ProcessBuilder("docker", "exec", REDIS_CONTAINER, "sh", "-c", shell);
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            String output = new String(process.getInputStream().readAllBytes(),
                StandardCharsets.UTF_8);
            Assertions.assertTrue(process.waitFor(60, java.util.concurrent.TimeUnit.SECONDS),
                "Redis 命令 60 秒未结束");
            Assertions.assertEquals(0, process.exitValue(), "Redis 命令执行失败：" + output);
        } catch (Exception e) {
            Assertions.fail("删除登录会话失败：" + e.getMessage());
        }
    }
}

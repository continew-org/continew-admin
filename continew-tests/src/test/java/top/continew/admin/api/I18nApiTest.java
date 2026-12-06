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
import io.restassured.specification.RequestSpecification;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 请求语言的 HTTP 契约；语言只属于单次请求，不写入账号。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class I18nApiTest extends L3FixtureSupport {

    private static final String SITE_PATH = "/system/common/dict/option/site";
    private static final String LANGUAGE = "Accept-Language";
    private static final String ZH_SUCCESS = "操作成功";
    private static final String EN_SUCCESS = "Operation successful";

    @Test
    void anonymousRequestsNegotiateByParameterThenHeader() {
        Response baseline = given().get(SITE_PATH);
        assertBizOk(baseline);
        assertThat(baseline.jsonPath().getString("msg")).isEqualTo(ZH_SUCCESS);
        Response english = given().header(LANGUAGE, "zh-CN;q=0.2,en-US;q=0.9").get(SITE_PATH);
        assertBizOk(english);
        assertThat(english.jsonPath().getString("msg")).isEqualTo(EN_SUCCESS);
        assertThat(english.jsonPath().getList("data"))
            .isEqualTo(baseline.jsonPath().getList("data"));
        Response explicit =
            given().queryParam("locale", "en_US").header(LANGUAGE, "zh").get(SITE_PATH);
        assertBizOk(explicit);
        assertThat(explicit.jsonPath().getString("msg")).isEqualTo(EN_SUCCESS);
        Response unsupported =
            given().queryParam("locale", "fr").header(LANGUAGE, "en").get(SITE_PATH);
        assertBizOk(unsupported);
        assertThat(unsupported.jsonPath().getString("msg")).isEqualTo(ZH_SUCCESS);
    }

    @Test
    void anonymousLoginFieldErrorsUseTheRequestLanguage() {
        Map<String, String> body = Map.of("authType", "EMAIL", "clientId", "field-validation",
            "captcha", "000000", "email", "invalid-email");
        assertLoginErrors(body, "邮箱格式不正确", "Email address is not in a valid format.");
    }

    @Test
    void requestLanguageDoesNotOutlastTheRequestAndTranslationWritesStayGuarded() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String owner = "qa_i18n_" + suffix;
        String password = "Qa9" + UUID.randomUUID().toString().substring(0, 16);
        String adminToken = loginAsDefaultAdmin();
        List<Long> users = new ArrayList<>();
        Long role = null;
        try {
            role = createRole(owner, owner);
            users.add(createUser(owner, owner, password, List.of(role)));
            String token = login(owner, password);
            assertInfo(asToken(token).header(LANGUAGE, "en"), owner, EN_SUCCESS);
            assertInfo(asToken(token).queryParam("locale", "zh-CN"), owner, ZH_SUCCESS);
            assertInfo(asToken(token), owner, ZH_SUCCESS);
            assertCannotEditTranslations(token);
        } finally {
            if (!users.isEmpty()) {
                removeFixtures(adminToken, USER_PATH, users);
            }
            if (role != null) {
                removeFixtures(adminToken, ROLE_PATH, List.of(role));
            }
        }
    }

    private void assertCannotEditTranslations(String token) {
        Response routes = asToken(token).queryParam("locale", "en").get(USER_ROUTE_PATH);
        assertBizOk(routes);
        assertThat(routes.jsonPath().getList("data")).isEmpty();
        Map<String, Map<String, Object>> bodies = Map.of(
            "/system/menu",
            Map.of("title", "测试菜单", "titleEn", "Test", "type", 2, "sort", 1, "status", 1),
            "/system/dict/item",
            Map.of("label", "测试标签", "labelEn", "Test", "value", "01", "dictId", 1));
        bodies.forEach((path, body) -> {
            Response denied =
                asToken(token).queryParam("locale", "en").contentType(ContentType.JSON)
                    .body(body).put(path + "/" + Long.MAX_VALUE);
            assertThat(denied.statusCode()).isEqualTo(403);
            assertThat(denied.jsonPath().getString("code")).isEqualTo("403");
        });
    }

    private void assertLoginErrors(Map<String, String> body, String chinese, String english) {
        for (Map.Entry<String, String> expectation : Map.of("zh-CN", chinese, "en-US", english)
            .entrySet()) {
            Response response = given().header(LANGUAGE, expectation.getKey())
                .contentType(ContentType.JSON).body(body).post("/auth/login");
            assertThat(response.statusCode()).isEqualTo(200);
            assertThat(response.jsonPath().getBoolean("success")).isFalse();
            assertThat(response.jsonPath().getString("code")).isEqualTo("400");
            assertThat(response.jsonPath().getString("msg")).isEqualTo(expectation.getValue());
            assertThat(response.jsonPath().<Object>get("data")).isNull();
        }
    }

    private void assertInfo(RequestSpecification request, String username, String message) {
        Response info = request.get(USER_INFO_PATH);
        assertBizOk(info);
        assertThat(info.jsonPath().getString("data.username")).isEqualTo(username);
        assertThat(info.jsonPath().getMap("data")).doesNotContainKey("locale");
        assertThat(info.jsonPath().getString("msg")).isEqualTo(message);
    }

    private void removeFixtures(String adminToken, String path, List<Long> ids) {
        assertBizOk(asToken(adminToken).contentType(ContentType.JSON).body(Map.of("ids", ids))
            .delete(path));
    }
}

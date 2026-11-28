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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 菜单和字典的双语 HTTP 契约。编辑仅针对本用例新建的记录。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class I18nDisplayApiTest extends L3FixtureSupport {

    private static final String EN = "en-US";
    private static final String ZH = "zh-CN";
    private static final String MENU = "/system/menu";
    private static final String DICT = "/system/dict";
    private static final String ITEM = DICT + "/item";
    private static final String OPTIONS = "/system/common/dict/";

    @Test
    void seededDictionaryAndEnumKeepTheirColorsValueTypesAndOrder() {
        for (String language : List.of(EN, ZH, EN)) {
            boolean english = EN.equals(language);
            List<Map<String, Object>> notices = rows(OPTIONS + "notice_type", language);
            assertThat(notices).extracting(row -> row.get("value")).containsExactly("1", "2");
            assertThat(notices).extracting(row -> row.get("extra")).containsExactly("primary",
                "success");
            assertThat(notices).extracting(row -> row.get("label")).containsExactly(
                english ? "Product News" : "产品新闻", english ? "Company Updates" : "企业动态");
            List<Map<String, Object>> status = rows(OPTIONS + "dis_enable_status_enum", language);
            assertThat(status).extracting(row -> row.get("value")).containsExactly(1, 2);
            assertThat(status).extracting(row -> row.get("extra")).containsExactly("success",
                "error");
            assertThat(status).extracting(row -> row.get("label")).containsExactly(
                english ? "Enabled" : "启用", english ? "Disabled" : "禁用");
        }
    }

    @Test
    void menuEditsPreserveThePrimaryTitleAndInvalidateWarmRouteData() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String path = "/i18n-" + suffix;
        Map<String, Object> menu = new HashMap<>(Map.of("parentId", 0, "type", 2,
            "name", "I18n" + suffix, "path", path, "component", "i18n/index",
            "permission", "qa:i18n:view", "sort", 7, "status", 1,
            "title", "主菜单" + suffix, "titleEn", "  Original title  "));
        long id = create(MENU, menu);
        try {
            assertMenu(id, menu, "Original title");
            menu.put("titleEn", "O'Brien {0}");
            update(MENU, id, menu);
            assertMenu(id, menu, "O'Brien {0}");
            menu.remove("titleEn");
            menu.put("title", "新主菜单" + suffix);
            update(MENU, id, menu);
            assertMenu(id, menu, "O'Brien {0}");
            menu.put("titleEn", null);
            update(MENU, id, menu);
            assertMenu(id, menu, "O'Brien {0}");
            menu.put("titleEn", "");
            update(MENU, id, menu);
            assertMenu(id, menu, null);
        } finally {
            delete(MENU, id);
        }
        for (String language : List.of(ZH, EN)) {
            assertThat(rows(USER_ROUTE_PATH, language))
                .noneMatch(row -> path.equals(row.get("path")));
        }
    }

    @Test
    void dictionaryItemEditsAndDeletionInvalidateBothDisplayLanguages() {
        String code = "i18n_" + UUID.randomUUID().toString().substring(0, 8);
        long dictId = create(DICT, Map.of("name", code, "code", code));
        try {
            assertThat(rows(OPTIONS + code, EN)).isEmpty();
            Map<String, Object> item = new HashMap<>(Map.of("dictId", dictId, "label", "主标签",
                "labelEn", "  First label  ", "value", "007", "color", "purple", "sort", 1,
                "status", 1));
            long id = create(ITEM, item);
            assertItem(id, dictId, code, "主标签", "First label");
            item.put("labelEn", "enum.auth_type_enum.EMAIL");
            update(ITEM, id, item);
            assertItem(id, dictId, code, "主标签", "enum.auth_type_enum.EMAIL");
            item.remove("labelEn");
            item.put("label", "新主标签");
            update(ITEM, id, item);
            assertItem(id, dictId, code, "新主标签", "enum.auth_type_enum.EMAIL");
            item.put("labelEn", null);
            update(ITEM, id, item);
            assertItem(id, dictId, code, "新主标签", "enum.auth_type_enum.EMAIL");
            item.put("labelEn", "  ");
            update(ITEM, id, item);
            assertItem(id, dictId, code, "新主标签", null);
            delete(ITEM, id);
            assertThat(rows(OPTIONS + code, EN)).isEmpty();
            assertThat(rows(OPTIONS + code, ZH)).isEmpty();
            item.put("labelEn", "Second label");
            create(ITEM, item);
            assertThat(rows(OPTIONS + code, EN)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("label", "Second label"));
        } finally {
            delete(DICT, dictId);
        }
        for (String language : List.of(EN, ZH)) {
            assertThat(rows(OPTIONS + code, language)).isEmpty();
        }
    }

    private void assertMenu(long id, Map<String, Object> menu, String translation) {
        String title = (String) menu.get("title");
        Response detail = request(EN).get(MENU + "/" + id);
        assertBizOk(detail);
        assertThat(detail.jsonPath().getString("data.title")).isEqualTo(title);
        assertThat(detail.jsonPath().getString("data.titleEn")).isEqualTo(translation);
        assertThat(rows(MENU + "/tree", EN))
            .filteredOn(row -> menu.get("path").equals(row.get("path")))
            .singleElement().satisfies(row -> {
                assertThat(row).containsEntry("title", title);
                assertThat(row.get("titleEn")).isEqualTo(translation);
            });
        Map<String, Object> chinese = route(menu.get("path"), ZH);
        Map<String, Object> english = route(menu.get("path"), EN);
        assertThat(chinese).containsEntry("title", title).containsEntry("name", menu.get("name"))
            .containsEntry("component", "i18n/index").containsEntry("permission", "qa:i18n:view");
        Map<String, Object> expected = new HashMap<>(chinese);
        expected.put("title", translation == null ? title : translation);
        assertThat(english).isEqualTo(expected);
        assertThat(route(menu.get("path"), ZH)).isEqualTo(chinese);
    }

    private Map<String, Object> route(Object path, String language) {
        return rows(USER_ROUTE_PATH, language).stream().filter(row -> path.equals(row.get("path")))
            .findFirst().orElseThrow();
    }

    private void assertItem(long id, long dictId, String code, String primary, String translation) {
        Response detail = request(EN).get(ITEM + "/" + id);
        assertBizOk(detail);
        assertThat(detail.jsonPath().getString("data.label")).isEqualTo(primary);
        assertThat(detail.jsonPath().getString("data.labelEn")).isEqualTo(translation);
        Response page = request(EN).queryParam("dictId", dictId).queryParam("page", 1)
            .queryParam("size", 10).get(ITEM);
        assertBizOk(page);
        assertThat(page.jsonPath().getList("data.list")).hasSize(1);
        assertThat(page.jsonPath().getString("data.list[0].label")).isEqualTo(primary);
        assertThat(page.jsonPath().getString("data.list[0].labelEn")).isEqualTo(translation);
        for (String language : List.of(EN, ZH, EN)) {
            String expected = EN.equals(language) && translation != null ? translation : primary;
            assertThat(rows(OPTIONS + code, language)).singleElement()
                .satisfies(row -> assertThat(row).containsEntry("label", expected)
                    .containsEntry("value", "007")
                    .containsEntry("extra", "purple").doesNotContainKey("labelEn"));
        }
    }

    private RequestSpecification request(String language) {
        return givenAuth().queryParam("locale", language);
    }

    private List<Map<String, Object>> rows(String path, String language) {
        Response response = request(language).get(path);
        assertBizOk(response);
        return response.jsonPath().getList("data");
    }

    private long create(String path, Map<String, Object> body) {
        Response response = request(EN).contentType(ContentType.JSON).body(body).post(path);
        assertBizOk(response);
        return response.jsonPath().getLong("data.id");
    }

    private void update(String path, long id, Map<String, Object> body) {
        assertBizOk(request(EN).contentType(ContentType.JSON).body(body).put(path + "/" + id));
    }

    private void delete(String path, long id) {
        assertBizOk(request(EN).contentType(ContentType.JSON).body(Map.of("ids", List.of(id)))
            .delete(path));
    }
}

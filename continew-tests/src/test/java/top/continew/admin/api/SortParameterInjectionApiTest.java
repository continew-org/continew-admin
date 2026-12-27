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

import io.restassured.response.Response;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 排序参数 SQL 注入 HTTP 回归测试。
 *
 * <p>
 * 对 CRUD 分页、列表、树、导出及自定义排序入口发送真实 GET 编码的恶意 {@code sort} 参数，
 * 断言请求被参数校验拒绝且业务表数据与结构无副作用；同时以合法实体字段与方向验证正常排序
 * 响应，排除端点本身不可用导致的误判。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class SortParameterInjectionApiTest extends L3FixtureSupport {

    private static final List<String> MALICIOUS_SORTS = List.of(
        "(select 1 from dual)#x.id,desc", "id)#,desc", "id;drop table sys_user,asc", "id --,asc",
        "id/*x*/,asc", "(select 1)#t1.id,desc", "if(1=1,id,name),asc", "id' ,asc", "id asc,desc");

    private static final String VALID_SORT = "createTime,desc";

    private static final List<String> TABLES = List.of("sys_user", "sys_dept", "sys_menu",
        "sys_role", "sys_file");

    @Test
    void maliciousSortParametersAreRejectedWithoutSideEffects() {
        loginAsDefaultAdmin();
        Map<String, Integer> beforeCounts = tableCounts();
        int logCountBefore = queryMysqlInt("SELECT COUNT(*) FROM sys_log");
        int adminBefore = queryMysqlInt(
            "SELECT COUNT(*) FROM sys_user WHERE id = 1 AND username = 'admin' AND deleted = 0");

        List<String> endpoints = List.of("/system/user", "/system/user/list",
            "/system/dept/tree", "/system/menu/tree", "/system/user/export", "/system/log",
            "/system/log/export/login", "/system/file/recycle");
        for (String endpoint : endpoints) {
            for (String payload : MALICIOUS_SORTS) {
                Response response = givenAuth().queryParam("sort", payload).get(endpoint);
                assertThat(response.statusCode())
                    .as("恶意排序参数 %s 访问 %s 应返回 HTTP 200 业务错误", payload, endpoint)
                    .isEqualTo(200);
                assertThat(response.jsonPath().getString("code"))
                    .as("恶意排序参数 %s 访问 %s 应以业务码 400 拒绝，响应体：%s", payload, endpoint,
                        sanitize(response.getBody().asString()))
                    .isEqualTo("400");
                assertThat(response.jsonPath().getString("msg")).as("拒绝消息应指向排序参数校验")
                    .contains("排序");
            }
        }

        assertThat(tableCounts()).as("恶意排序请求不得新增或删除任何业务数据")
            .isEqualTo(beforeCounts);
        assertThat(queryMysqlInt("SELECT COUNT(*) FROM sys_log"))
            .as("恶意排序请求不得删除既有日志数据").isGreaterThanOrEqualTo(logCountBefore);
        assertThat(queryMysqlInt(
            "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = DATABASE() "
                + "AND table_name IN ('sys_user','sys_dept','sys_menu','sys_role','sys_log',"
                + "'sys_file')"))
            .as("恶意排序请求不得删除业务表").isEqualTo(6);
        assertThat(queryMysqlInt(
            "SELECT COUNT(*) FROM sys_user WHERE id = 1 AND username = 'admin' AND deleted = 0"))
            .as("sql 注入尝试不得删除或篡改 admin 用户")
            .isEqualTo(adminBefore);
    }

    @Test
    void validSortParametersReturnNormalResponses() {
        for (String endpoint : List.of("/system/user", "/system/user/list", "/system/log",
            "/system/file/recycle")) {
            Response response = givenAuth().queryParam("sort", VALID_SORT).get(endpoint);
            assertBizOk(response);
            Object data = response.jsonPath().get("data");
            assertThat(data).as("合法排序 %s 访问 %s 应返回正常数据结构", VALID_SORT, endpoint)
                .isNotNull();
        }

        Response userPage = givenAuth().queryParam("sort", VALID_SORT).get("/system/user");
        assertBizOk(userPage);
        assertThat(userPage.jsonPath().getList("data.list")).as("用户分页应返回列表结构")
            .isNotNull();
        Response userList = givenAuth().queryParam("sort", VALID_SORT).get("/system/user/list");
        assertBizOk(userList);
        assertThat(userList.jsonPath().getList("data")).as("用户列表应返回数组结构").isNotNull();
        Response deptTree = givenAuth().queryParam("sort", VALID_SORT).get("/system/dept/tree");
        assertBizOk(deptTree);
        assertThat(deptTree.jsonPath().getList("data")).as("部门树应返回节点数组").isNotNull();
        Response menuTree = givenAuth().queryParam("sort", VALID_SORT).get("/system/menu/tree");
        assertBizOk(menuTree);
        assertThat(menuTree.jsonPath().getList("data")).as("菜单树应返回节点数组").isNotNull();

        for (String endpoint : List.of("/system/user/export", "/system/log/export/login")) {
            Response export = givenAuth().queryParam("sort", VALID_SORT).get(endpoint);
            assertThat(export.statusCode()).as("合法排序导出 %s 应返回 HTTP 200", endpoint)
                .isEqualTo(200);
            assertThat(export.getHeader("Content-Disposition")).as("导出响应应携带下载文件名")
                .contains("attachment");
            assertThat(export.asByteArray()).as("导出响应体不应为空").isNotEmpty();
        }
    }

    private Map<String, Integer> tableCounts() {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(table, queryMysqlInt("SELECT COUNT(*) FROM " + table));
        }
        return counts;
    }
}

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

import cn.idev.excel.FastExcelFactory;
import cn.idev.excel.annotation.ExcelProperty;
import cn.idev.excel.read.listener.PageReadListener;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import lombok.Data;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 字段策略与导入入口的 L3 权限回归测试。
 *
 * <p>
 * 字段策略用例通过真实角色数据权限配置验证隐藏/只读字段在分页、列表、详情、个人中心、
 * 导出与更新请求中的行为，并保留同角色合法更新作为成功对照；导入入口用例验证无导入权限时
 * 模板与解析均被拒绝，授权后模板下载成功且解析请求可达，同时校验导入提交对隐藏字段的
 * 写入拒绝及业务表无副作用。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class FieldPolicyAndImportApiTest extends L3FixtureSupport {

    private static final String FIELD_PERMISSION_PATH = "/system/user/field/permission";
    private static final String IMPORT_TEMPLATE_PATH = "/system/user/import/template";
    private static final String IMPORT_PARSE_PATH = "/system/user/import/parse";
    private static final List<Long> USER_BASE_MENUS = List.of(1000L, 1010L, 1011L, 1012L, 1013L,
        1014L);

    @Test
    @SuppressWarnings("java:S5961")
    void fieldPolicyHidesAndProtectsWritesWithValidUpdateControl() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp % 1000000000L);
        String roleCode = "qa_field_" + suffix;
        String actorUsername = "qa_field_actor_" + suffix;
        String targetUsername = "qa_field_target_" + suffix;
        String password = "QaField1" + suffix;
        String originalEmail = targetUsername + "@qa.example.test";
        String originalPhone = "138" + String.format("%08d", timestamp % 100000000L);
        String originalNickname = "qa_field_nick";
        String actorEmail = actorUsername + "@qa.example.test";
        String actorPhone = "137" + String.format("%08d", timestamp % 100000000L);
        Long roleId = null;
        Long actorId = null;
        Long targetId = null;
        try {
            loginAsDefaultAdmin();
            roleId = createRole("qa_field_role_" + suffix, roleCode);
            updateRolePermission(roleId, USER_BASE_MENUS);
            actorId = createContactUser(actorUsername, "qa_field_actor", password, roleId,
                actorEmail, actorPhone);
            targetId = createContactUser(targetUsername, originalNickname, password, roleId,
                originalEmail, originalPhone);

            Response configured = configureFieldPolicy(roleId);
            assertBizOk(configured);

            String actorToken = login(actorUsername, password);
            Response metadata = asToken(actorToken).get(FIELD_PERMISSION_PATH);
            assertBizOk(metadata);
            List<Map<String, Object>> permissions = metadata.jsonPath()
                .getList("data");
            Map<String, Object> phonePolicy = findField(permissions, "phone");
            Map<String, Object> emailPolicy = findField(permissions, "email");
            assertThat(phonePolicy).as("字段权限元数据应包含 phone").isNotNull();
            assertThat(emailPolicy).as("字段权限元数据应包含 email").isNotNull();
            assertThat(((Number) phonePolicy.get("access")).intValue())
                .as("phone 应被合并为隐藏（4）").isEqualTo(4);
            assertThat(((Number) emailPolicy.get("access")).intValue())
                .as("email 应被合并为只读（2）").isEqualTo(2);

            Response listed = asToken(actorToken).get(USER_PATH + "/list?page=1&size=100");
            assertBizOk(listed);
            Map<String, Object> listedTarget = findUser(listed.jsonPath().getList("data"),
                targetId);
            assertThat(listedTarget).as("列表应包含目标用户").isNotNull();
            assertThat(listedTarget).as("列表响应中隐藏字段应为空且只读字段保留原值")
                .containsEntry("phone", null)
                .containsEntry("email", originalEmail);

            Response paged = asToken(actorToken).get(USER_PATH + "?page=1&size=100");
            assertBizOk(paged);
            Map<String, Object> pagedTarget = findUser(paged.jsonPath().getList("data.list"),
                targetId);
            assertThat(pagedTarget).as("分页应包含目标用户").isNotNull();
            assertThat(pagedTarget).as("分页响应中隐藏字段应为空且只读字段保留原值")
                .containsEntry("phone", null)
                .containsEntry("email", originalEmail);

            Response detail = asToken(actorToken).get(USER_PATH + "/" + targetId);
            assertBizOk(detail);
            Map<String, Object> detailData = detail.jsonPath().getMap("data");
            assertThat(detailData.get("phone")).as("详情响应中隐藏字段应为空").isNull();
            assertThat(detail.jsonPath().getString("data.email")).as("详情响应中只读字段应保留原值")
                .isEqualTo(originalEmail);

            Response profile = asToken(actorToken).get(USER_INFO_PATH);
            assertBizOk(profile);
            assertThat(profile.jsonPath().getString("data.phone"))
                .as("个人中心隐藏字段应为 null（Jackson 3 对 null 值不调用脱敏序列化器）")
                .isNull();
            int at = actorEmail.indexOf('@');
            String maskedActorEmail = actorEmail.charAt(0) + "*".repeat(at - 1) + actorEmail
                .substring(at);
            assertThat(profile.jsonPath().getString("data.email"))
                .as("个人中心只读字段应保留原值并按整体脱敏展示")
                .isEqualTo(maskedActorEmail);

            long contactDigestBefore = queryCurrentUserDigest(targetId);
            Map<String, Object> updateBody = userBody(targetUsername, originalNickname,
                password, roleId, originalEmail);
            updateBody.put("phone", "13900000000");
            Response hiddenWrite = asToken(actorToken).contentType(ContentType.JSON)
                .body(updateBody)
                .put(USER_PATH + "/" + targetId);
            assertBizRejected(hiddenWrite, "隐藏字段主动提交应被拒绝", "system.dataField.hiddenWrite",
                "隐藏");
            Assertions.assertEquals(contactDigestBefore, queryCurrentUserDigest(targetId),
                "隐藏字段被拒绝后不得改变联系人数据");

            updateBody = userBody(targetUsername, originalNickname, password, roleId,
                "qa_changed_" + suffix + "@qa.example.test");
            updateBody.remove("phone");
            Response readOnlyWrite = asToken(actorToken).contentType(ContentType.JSON)
                .body(updateBody)
                .put(USER_PATH + "/" + targetId);
            assertBizRejected(readOnlyWrite, "只读字段改值应被拒绝",
                "system.dataField.readOnlyWrite", "只读");
            Assertions.assertEquals(contactDigestBefore, queryCurrentUserDigest(targetId),
                "只读字段被拒绝后不得改变联系人数据");

            updateBody = userBody(targetUsername, originalNickname + "_new", password, roleId,
                originalEmail);
            updateBody.remove("phone");
            Response updated = asToken(actorToken).contentType(ContentType.JSON)
                .body(updateBody)
                .put(USER_PATH + "/" + targetId);
            assertBizOk(updated);
            loginAsDefaultAdmin();
            Response adminDetail = givenAuth().get(USER_PATH + "/" + targetId);
            assertBizOk(adminDetail);
            assertThat(adminDetail.jsonPath().getString("data.nickname"))
                .as("合法更新应写入新昵称").isEqualTo(originalNickname + "_new");
            assertThat(adminDetail.jsonPath().getString("data.phone"))
                .as("隐藏字段在合法更新后应保持原值").isEqualTo(originalPhone);
            assertThat(adminDetail.jsonPath().getString("data.email"))
                .as("只读字段在合法更新后应保持原值").isEqualTo(originalEmail);
            Assertions.assertEquals(contactDigestBefore, queryCurrentUserDigest(targetId),
                "合法更新不得改动隐藏/只读字段");
        } finally {
            loginAsDefaultAdmin();
            if (targetId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(targetId)));
            }
            if (actorId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(actorId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    @Test
    void exportAppliesFieldPolicyWithoutLeakingHiddenFields() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp % 1000000000L);
        String roleCode = "qa_export_" + suffix;
        String actorUsername = "qa_export_actor_" + suffix;
        String targetUsername = "qa_export_target_" + suffix;
        String password = "QaExport1" + suffix;
        String originalEmail = targetUsername + "@qa.example.test";
        String originalPhone = "136" + String.format("%08d", timestamp % 100000000L);
        Long roleId = null;
        Long actorId = null;
        Long targetId = null;
        try {
            loginAsDefaultAdmin();
            roleId = createRole("qa_export_role_" + suffix, roleCode);
            updateRolePermission(roleId, List.of(1000L, 1010L, 1011L, 1016L));
            actorId = createUser(actorUsername, "qa_export_actor", password, List.of(roleId));
            targetId = createContactUser(targetUsername, "qa_export_nick", password, roleId,
                originalEmail, originalPhone);

            Response configured = configureFieldPolicy(roleId);
            assertBizOk(configured);

            String actorToken = login(actorUsername, password);
            Response exported = asToken(actorToken)
                .get(USER_PATH + "/export?description=" + targetUsername);
            assertThat(exported.statusCode()).as("授权后导出应返回 HTTP 200").isEqualTo(200);
            byte[] content = exported.asByteArray();
            assertThat(content).as("导出响应体不应为空").isNotEmpty();

            List<ExportUserRow> rows = readExportedRows(content);
            ExportUserRow targetRow = rows.stream()
                .filter(row -> targetUsername.equals(row.getUsername()))
                .findFirst()
                .orElse(null);
            assertThat(targetRow).as("导出应包含目标用户").isNotNull();
            assertThat(targetRow.getPhone()).as("导出中隐藏字段应为空").isNull();
            assertThat(targetRow.getEmail()).as("导出中只读字段应保留原值")
                .isEqualTo(originalEmail);
        } finally {
            loginAsDefaultAdmin();
            if (targetId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(targetId)));
            }
            if (actorId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(actorId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    @Test
    void importEntryRejectsMissingPermissionAndAllowsAuthorizedDownload() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp % 1000000000L);
        String roleCode = "qa_import_" + suffix;
        String actorUsername = "qa_import_actor_" + suffix;
        String password = "QaImport1" + suffix;
        Long roleId = null;
        Long actorId = null;
        int userCountBefore;
        String importKey = null;
        try {
            loginAsDefaultAdmin();
            roleId = createRole("qa_import_role_" + suffix, roleCode);
            updateRolePermission(roleId, USER_BASE_MENUS);
            actorId = createUser(actorUsername, "qa_import_actor", password, List.of(roleId));
            userCountBefore = queryMysqlInt("SELECT COUNT(*) FROM sys_user");

            String actorToken = login(actorUsername, password);
            Response deniedTemplate = asToken(actorToken).get(IMPORT_TEMPLATE_PATH);
            assertThat(deniedTemplate.statusCode()).as("无导入权限下载模板应返回 HTTP 403")
                .isEqualTo(403);
            assertThat(deniedTemplate.jsonPath().getString("code")).isEqualTo("403");

            Response deniedParse = asToken(actorToken)
                .multiPart("file", "import.xlsx", new byte[] {1, 2, 3},
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .post(IMPORT_PARSE_PATH);
            assertThat(deniedParse.statusCode()).as("无导入权限解析导入文件应返回 HTTP 403")
                .isEqualTo(403);
            assertThat(deniedParse.jsonPath().getString("code")).isEqualTo("403");

            loginAsDefaultAdmin();
            updateRolePermission(roleId, List.of(1000L, 1010L, 1011L, 1017L));
            actorToken = login(actorUsername, password);
            Response template = asToken(actorToken).get(IMPORT_TEMPLATE_PATH);
            assertThat(template.statusCode()).as("授权后下载模板应返回 HTTP 200")
                .isEqualTo(200);
            assertThat(template.getHeader("Content-Disposition")).as("模板响应应携带下载文件名")
                .contains("attachment");
            byte[] templateBytes = template.asByteArray();
            assertThat(templateBytes).as("模板响应体不应为空").isNotEmpty();

            Response parse = asToken(actorToken)
                .multiPart("file", "template.xlsx", templateBytes,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .post(IMPORT_PARSE_PATH);
            assertBizOk(parse);
            importKey = parse.jsonPath().getString("data.importKey");
            assertThat(importKey).as("授权解析应返回导入会话 Key").isNotBlank();
            Assertions.assertEquals(userCountBefore,
                queryMysqlInt("SELECT COUNT(*) FROM sys_user"), "导入解析与权限拒绝不得写入用户");
        } finally {
            if (importKey != null) {
                deleteRedisByPattern("SYSTEM:DATA_IMPORT:" + importKey);
            }
            loginAsDefaultAdmin();
            if (actorId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(actorId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    @Test
    void importRejectsRowsSubmittingHiddenFieldValues() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp % 1000000000L);
        String roleCode = "qa_imph_" + suffix;
        String roleName = "qa_imph_role_" + suffix;
        String actorUsername = "qa_imph_actor_" + suffix;
        String importUsername = "qa_imph_row_" + suffix;
        String password = "QaImph1" + suffix;
        String importPhone = "135" + String.format("%08d", timestamp % 100000000L);
        Long roleId = null;
        Long actorId = null;
        int userCountBefore;
        String importKey = null;
        try {
            loginAsDefaultAdmin();
            roleId = createRole(roleName, roleCode);
            updateRolePermission(roleId, List.of(1000L, 1010L, 1011L, 1017L));
            actorId = createUser(actorUsername, "qa_imph_actor", password, List.of(roleId));
            userCountBefore = queryMysqlInt("SELECT COUNT(*) FROM sys_user");

            Response configured = configureFieldPolicy(roleId);
            assertBizOk(configured);

            String actorToken = login(actorUsername, password);
            byte[] importFile = buildImportXlsx(importUsername, "qa_imph_nick", password,
                "Xxx科技有限公司", roleName, "男", "", importPhone, "qa_imph_desc");
            Response parse = asToken(actorToken)
                .multiPart("file", "import.xlsx", importFile,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .post(IMPORT_PARSE_PATH);
            assertBizOk(parse);
            importKey = parse.jsonPath().getString("data.importKey");
            assertThat(importKey).as("解析应返回导入会话 Key").isNotBlank();

            Map<String, Object> submitBody = new HashMap<>();
            submitBody.put("importKey", importKey);
            submitBody.put("duplicateUser", 3);
            submitBody.put("duplicateEmail", 3);
            submitBody.put("duplicatePhone", 3);
            Response submitted = asToken(actorToken).contentType(ContentType.JSON)
                .body(submitBody)
                .post(USER_PATH + "/import");
            assertBizRejected(submitted, "导入提交隐藏字段值应被拒绝", "system.dataField.hiddenWrite",
                "隐藏");
            Assertions.assertEquals(userCountBefore,
                queryMysqlInt("SELECT COUNT(*) FROM sys_user"), "被拒绝的导入不得写入用户");
        } finally {
            if (importKey != null) {
                deleteRedisByPattern("SYSTEM:DATA_IMPORT:" + importKey);
            }
            loginAsDefaultAdmin();
            if (actorId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(actorId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    private Response configureFieldPolicy(Long roleId) {
        Map<String, Object> body = new HashMap<>();
        body.put("dataScope", 1);
        body.put("deptIds", List.of());
        body.put("deptCheckStrictly", false);
        body.put("ruleIds", List.of());
        body.put("fields", List.of(Map.of("resourceFieldId", 3, "access", 4),
            Map.of("resourceFieldId", 4, "access", 2)));
        return givenAuth().contentType(ContentType.JSON)
            .body(body)
            .put(ROLE_PATH + "/" + roleId + "/dataPermission");
    }

    private Long createContactUser(String username, String nickname, String password, Long roleId,
        String email, String phone) {
        Map<String, Object> body = userBody(username, nickname, password, roleId, email);
        body.put("phone", phone);
        Response response = givenAuth().contentType(ContentType.JSON)
            .body(body)
            .post(USER_PATH);
        assertBizOk(response);
        return response.jsonPath().getLong("data.id");
    }

    private Map<String, Object> userBody(String username, String nickname, String password,
        Long roleId, String email) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("nickname", nickname);
        body.put("password", encryptByRsa(password));
        body.put("email", email);
        body.put("gender", 1);
        body.put("deptId", 1L);
        body.put("roleIds", List.of(roleId));
        body.put("status", 1);
        return body;
    }

    private static Map<String, Object> findField(List<Map<String, Object>> fields, String key) {
        return fields.stream().filter(item -> key.equals(item.get("fieldKey"))).findFirst()
            .orElse(null);
    }

    private static Map<String, Object> findUser(List<Map<String, Object>> users, Long id) {
        return users.stream()
            .filter(item -> String.valueOf(id).equals(String.valueOf(item.get("id"))))
            .findFirst().orElse(null);
    }

    private static long queryCurrentUserDigest(Long userId) {
        return queryMysqlLong("SELECT CRC32(CONCAT(IFNULL(phone,''),'|',IFNULL(email,''))) "
            + "FROM sys_user WHERE id = " + userId);
    }

    private static byte[] buildImportXlsx(String username, String nickname, String password,
        String deptName, String roleName, String gender, String email, String phone,
        String description) {
        List<List<String>> head = List.of(List.of("用户名"), List.of("昵称"), List.of("密码"),
            List.of("所属部门"), List.of("角色"), List.of("性别"), List.of("邮箱"), List.of("手机号码"),
            List.of("描述"));
        List<Object> row = List.of(username, nickname, password, deptName, roleName, gender, email,
            phone, description);
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            FastExcelFactory.write(out)
                .head(head)
                .sheet("Sheet1")
                .doWrite(List.of(row));
            return out.toByteArray();
        } catch (IOException e) {
            throw new AssertionError("构建导入文件失败", e);
        }
    }

    private static List<ExportUserRow> readExportedRows(byte[] content) {
        List<ExportUserRow> result = new ArrayList<>();
        PageReadListener<ExportUserRow> listener = new PageReadListener<>(result::addAll);
        FastExcelFactory.read(new ByteArrayInputStream(content), ExportUserRow.class, listener)
            .sheet()
            .doRead();
        return result;
    }

    /**
     * 用户导出文件行，按表头名匹配用户名、手机号码与邮箱列。
     *
     * @author Charles7c
     * @since 5.0.0
     */
    @Data
    public static class ExportUserRow {

        @ExcelProperty("用户名")
        private String username;

        @ExcelProperty("手机号码")
        private String phone;

        @ExcelProperty("邮箱")
        private String email;
    }

    private static void assertBizRejected(Response response, String stage, String expectedCode,
        String messagePart) {
        Assertions.assertEquals(200, response.statusCode(), stage + "：业务拒绝应以 HTTP 200 返回");
        Assertions.assertEquals(expectedCode, response.jsonPath().getString("code"),
            stage + "：期望业务码 " + expectedCode + "，响应体：" + sanitize(response.getBody().asString()));
        assertThat(response.jsonPath().getString("msg")).as(stage + "：拒绝消息应包含字段策略提示")
            .contains(messagePart);
    }
}

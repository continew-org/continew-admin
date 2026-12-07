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

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 赋权路径垂直越权黑盒回归：平台身份、内置角色、基础角色资料与套餐上限四类入口均须在
 * HTTP 层拒绝越权请求。
 *
 * <p>
 * 用例只依赖 L3 既有基座：平台侧默认超管、临时套餐 + 租户用于构造「非平台身份」环境。
 * 负例覆盖无平台身份、内置对象、跨租户部门、套餐外菜单与不存在资源；菜单授权的操作者
 * 权限超集语义不在本套用例内（system:role:updatePermission 为高信任配置权限）。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class VerticalPrivilegeEscalationApiTest extends L3FixtureSupport {

    /**
     * 平台接口只认服务端身份：租户管理员即使携带租户头访问租户管理 CRUD，也不因权限码放行；
     * 平台超管同端点正常返回。
     */
    @Test
    void tenantManagementRejectsTenantAdminButAllowsPlatformSuperAdmin() {
        long timestamp = System.currentTimeMillis();
        String tenantAdmin = "qa_vpe_admin_" + timestamp;
        String tenantAdminPassword = "QaVpe1" + timestamp;
        Long packageId = null;
        Long tenantId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            packageId = createPackage("QA-VPE-" + timestamp + "-PKG");
            tenantId = createTenant("qa_vpe_t_" + timestamp, "qa-vpe-" + timestamp + ".test.local",
                packageId, tenantAdmin, tenantAdminPassword);

            // 正向：平台超管（服务端写入的 super_admin + 默认租户）可访问
            assertBizOk(givenAuth().get(TENANT_PATH));

            // 反向：租户管理员拥有租户内权限，但不是服务端认定的平台身份，CRUD 入口直接拒绝
            useTenant(tenantId);
            String tenantToken = login(tenantAdmin, tenantAdminPassword);
            Response rejected = asToken(tenantToken, tenantId).get(TENANT_PATH);
            assertBizRejected(rejected, "租户管理员访问租户管理", "仅平台超级管理员可执行该操作");
        } finally {
            cleanupPlatformSide();
            if (tenantId != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId);
            }
            if (packageId != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId);
            }
        }
    }

    /**
     * 内置角色不可经用户改角色接口分配：即使操作者是平台超管，PATCH 内置角色也须拒绝，
     * 避免「配置可见但不可分配」的角色被绕开管控。
     */
    @Test
    void builtInRoleCannotBeAssignedThroughUserRolePatch() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_vpe_" + timestamp;
        Long roleId = null;
        Long userId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            Long builtInRoleId = findRoleIdByCode("super_admin");
            roleId = createRole("QA-VPE-" + timestamp + "-R", roleCode);
            userId = createUser("qa_vpe_u_" + timestamp, "QaVpe", "QaVpe1" + timestamp,
                List.of(roleId));

            Response rejected = givenAuth().contentType(ContentType.JSON)
                .body(Map.of("roleIds", List.of(builtInRoleId)))
                .patch(USER_PATH + "/" + userId + "/role");
            assertBizRejected(rejected, "分配内置角色", "系统内置角色");
        } finally {
            if (userId != null) {
                deleteQuietly(USER_PATH, Map.of("ids", List.of(userId)));
            }
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    /**
     * 基础角色资料接口不受理数据权限字段：新增与修改携带 dataScope/deptIds 均被忽略，
     * 数据范围保持服务端默认（仅本人），不存在「界面隐藏但可提交」的篡改路径。
     */
    @Test
    void ordinaryRoleProfileCannotAlterDataScopeOrDepts() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_vpe_" + timestamp;
        Long roleId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            Map<String, Object> tampered = new HashMap<>();
            tampered.put("name", "QA-VPE-" + timestamp + "-R");
            tampered.put("code", roleCode);
            tampered.put("sort", 1);
            tampered.put("dataScope", 1);
            tampered.put("deptIds", List.of(1L));
            tampered.put("deptCheckStrictly", true);
            Response created = givenAuth().contentType(ContentType.JSON)
                .body(tampered)
                .post(ROLE_PATH);
            assertBizOk(created);
            roleId = created.jsonPath().getLong("data.id");

            assertDataScopeIsDefault(roleId, "新增");

            Response updated = givenAuth().contentType(ContentType.JSON)
                .body(tampered)
                .put(ROLE_PATH + "/" + roleId);
            assertBizOk(updated);

            assertDataScopeIsDefault(roleId, "修改");
        } finally {
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    /**
     * 租户内角色授权受套餐上限约束：套餐内菜单可保存，套餐外菜单整体拒绝（不做静默截断）。
     */
    @Test
    void tenantRolePermissionRejectsMenuOutOfPackage() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_vpe_tr_" + timestamp;
        String tenantAdmin = "qa_vpe_admin_" + timestamp;
        String tenantAdminPassword = "QaVpe1" + timestamp;
        Long packageId = null;
        Long tenantId = null;
        Long tenantRoleId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            // 平台侧先取套餐菜单样本，随后以租户管理员身份在租户作用域执行授权
            Long inPackageMenuId = collectFirstThirtyMenuIds().get(0);
            packageId = createPackage("QA-VPE-" + timestamp + "-PKG");
            tenantId = createTenant("qa_vpe_t_" + timestamp, "qa-vpe-" + timestamp + ".test.local",
                packageId, tenantAdmin, tenantAdminPassword);

            // 会话只能访问登录时的租户，租户内授权必须由租户管理员自身发起
            useTenant(tenantId);
            login(tenantAdmin, tenantAdminPassword);
            Long createdRoleId = createRole("QA-VPE-" + timestamp + "-TR", roleCode);
            tenantRoleId = createdRoleId;

            // 正向：套餐内菜单可保存
            Response inside = givenAuth().contentType(ContentType.JSON)
                .body(Map.of("menuIds", List.of(inPackageMenuId)))
                .put(ROLE_PATH + "/" + tenantRoleId + "/permission");
            assertBizOk(inside);

            // 反向：套餐外菜单整体拒绝
            Response outside = givenAuth().contentType(ContentType.JSON)
                .body(Map.of("menuIds", List.of(987654321012345L)))
                .put(ROLE_PATH + "/" + tenantRoleId + "/permission");
            assertBizRejected(outside, "套餐外菜单授权", "所选菜单超出当前租户套餐范围");
        } finally {
            if (tenantRoleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(tenantRoleId)));
            }
            cleanupPlatformSide();
            if (tenantId != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId);
            }
            if (packageId != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId);
            }
        }
    }

    /**
     * 平台侧授权同样校验菜单存在性：提交不存在的菜单 ID 时整体拒绝，而非静默写入空关联。
     */
    @Test
    void rolePermissionRejectsUnknownMenu() {
        long timestamp = System.currentTimeMillis();
        Long roleId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            roleId = createRole("QA-VPE-" + timestamp + "-R", "qa_vpe_" + timestamp);

            Response rejected = givenAuth().contentType(ContentType.JSON)
                .body(Map.of("menuIds", List.of(987654321012345L)))
                .put(ROLE_PATH + "/" + roleId + "/permission");
            assertBizRejected(rejected, "不存在菜单授权", "所选菜单不存在或已删除");
        } finally {
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    /**
     * 数据权限部门须存在：提交不存在的部门 ID 时整批拒绝，不写入 sys_role_dept。
     */
    @Test
    void roleDataPermissionRejectsUnknownDept() {
        long timestamp = System.currentTimeMillis();
        Long roleId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            roleId = createRole("QA-VPE-" + timestamp + "-RD", "qa_vpe_rd_" + timestamp);

            Response rejected = givenAuth().contentType(ContentType.JSON)
                .body(dataPermissionBody(List.of(987654321012345L)))
                .put(ROLE_PATH + "/" + roleId + "/dataPermission");
            assertBizRejected(rejected, "不存在部门的数据权限", "所选部门不存在、已删除或不属于当前租户");
        } finally {
            if (roleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(roleId)));
            }
        }
    }

    /**
     * 数据权限部门须属于当前租户：租户管理员提交平台默认租户的部门 ID 时整批拒绝。
     */
    @Test
    void tenantRoleDataPermissionRejectsCrossTenantDept() {
        long timestamp = System.currentTimeMillis();
        String roleCode = "qa_vpe_xd_" + timestamp;
        String tenantAdmin = "qa_vpe_admin_" + timestamp;
        String tenantAdminPassword = "QaVpe1" + timestamp;
        Long packageId = null;
        Long tenantId = null;
        Long tenantRoleId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            packageId = createPackage("QA-VPE-" + timestamp + "-PKG");
            tenantId = createTenant("qa_vpe_t_" + timestamp, "qa-vpe-" + timestamp + ".test.local",
                packageId, tenantAdmin, tenantAdminPassword);

            useTenant(tenantId);
            login(tenantAdmin, tenantAdminPassword);
            tenantRoleId = createRole("QA-VPE-" + timestamp + "-XD", roleCode);

            // 部门 ID 1 属于平台默认租户，租户行级隔离下不应被当前租户解析到
            Response rejected = givenAuth().contentType(ContentType.JSON)
                .body(dataPermissionBody(List.of(1L)))
                .put(ROLE_PATH + "/" + tenantRoleId + "/dataPermission");
            assertBizRejected(rejected, "跨租户部门的数据权限", "所选部门不存在、已删除或不属于当前租户");
        } finally {
            if (tenantRoleId != null) {
                deleteQuietly(ROLE_PATH, Map.of("ids", List.of(tenantRoleId)));
            }
            cleanupPlatformSide();
            if (tenantId != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId);
            }
            if (packageId != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId);
            }
        }
    }

    /**
     * 角色侧分配用户不得越过当前租户：平台超管 ID 与他租户用户 ID 整批拒绝，不落
     * {@code sys_user_role}，也不得用当前租户角色覆盖目标用户在线会话。
     */
    @Test
    void roleAssignRejectsForeignUsersWithoutTouchingTheirSessions() {
        long timestamp = System.currentTimeMillis();
        String admin1 = "qa_vpe_ra1_" + timestamp;
        String admin2 = "qa_vpe_ra2_" + timestamp;
        String password1 = "QaVpeR1" + timestamp;
        String password2 = "QaVpeR2" + timestamp;
        Long packageId1 = null;
        Long packageId2 = null;
        Long tenantId1 = null;
        Long tenantId2 = null;
        Long targetRoleId = null;
        Long initRoleId = null;
        Long normalUserId = null;
        try {
            useTenant(DEFAULT_TENANT_ID);
            String platformToken = loginAsDefaultAdmin();
            Long platformUserId = userInfo(platformToken, DEFAULT_TENANT_ID)
                .jsonPath()
                .getLong("data.id");
            final Set<String> platformRolesBefore = rolesOf(userInfo(platformToken,
                DEFAULT_TENANT_ID));
            final Set<String> platformPermissionsBefore =
                new HashSet<>(permissionsOf(userInfo(platformToken, DEFAULT_TENANT_ID)));

            packageId1 = createPackage("QA-VPE-RA1-" + timestamp + "-PKG");
            tenantId1 = createTenant("qa_vpe_ra1_t_" + timestamp,
                "qa-vpe-ra1-" + timestamp + ".test.local", packageId1, admin1, password1);
            packageId2 = createPackage("QA-VPE-RA2-" + timestamp + "-PKG");
            tenantId2 = createTenant("qa_vpe_ra2_t_" + timestamp,
                "qa-vpe-ra2-" + timestamp + ".test.local", packageId2, admin2, password2);

            // 他租户目标会话快照
            useTenant(tenantId2);
            String tenant2Token = login(admin2, password2);
            Response tenant2InfoBefore = userInfo(tenant2Token, tenantId2);
            assertBizOk(tenant2InfoBefore);
            Long foreignUserId = tenant2InfoBefore.jsonPath().getLong("data.id");
            Set<String> tenant2RolesBefore = rolesOf(tenant2InfoBefore);
            Set<String> tenant2PermissionsBefore =
                new HashSet<>(permissionsOf(tenant2InfoBefore));

            // 租户 1 管理员创建目标角色与初始角色，并准备同租户用户
            useTenant(tenantId1);
            String tenant1Token = login(admin1, password1);
            targetRoleId = createRole("QA-VPE-RA-" + timestamp + "-T", "qa_vpe_ra" + timestamp);
            initRoleId = createRole("QA-VPE-RA-" + timestamp + "-I", "qa_vpe_ri" + timestamp);
            Long deptId = userInfo(tenant1Token, tenantId1).jsonPath().getLong("data.deptId");
            normalUserId = createTenantUser(tenant1Token, tenantId1, deptId,
                "qa_vpe_ra_u_" + timestamp, initRoleId);

            Response platformRejected = asToken(tenant1Token, tenantId1)
                .contentType(ContentType.JSON)
                .body(List.of(platformUserId))
                .post(ROLE_PATH + "/" + targetRoleId + "/user");
            assertBizRejected(platformRejected, "角色侧分配平台超管", "用户不存在");

            Response foreignRejected = asToken(tenant1Token, tenantId1)
                .contentType(ContentType.JSON)
                .body(List.of(foreignUserId))
                .post(ROLE_PATH + "/" + targetRoleId + "/user");
            assertBizRejected(foreignRejected, "角色侧分配他租户用户", "用户不存在");
            Assertions.assertTrue(roleUserIds(tenant1Token, tenantId1, targetRoleId).isEmpty(),
                "越权分配整批拒绝后不得写入 sys_user_role");

            // 目标会话未被当前租户角色覆盖
            Response tenant2InfoAfter = userInfo(tenant2Token, tenantId2);
            assertBizOk(tenant2InfoAfter);
            Assertions.assertEquals(tenant2RolesBefore, rolesOf(tenant2InfoAfter),
                "他租户用户角色不得被当前租户角色覆盖");
            Assertions.assertEquals(tenant2PermissionsBefore,
                new HashSet<>(permissionsOf(tenant2InfoAfter)), "他租户用户权限不得被覆盖");

            Response platformInfoAfter = userInfo(platformToken, DEFAULT_TENANT_ID);
            assertBizOk(platformInfoAfter);
            Assertions.assertEquals(platformRolesBefore, rolesOf(platformInfoAfter),
                "平台超管角色不得被当前租户角色覆盖");
            Assertions.assertEquals(platformPermissionsBefore,
                new HashSet<>(permissionsOf(platformInfoAfter)), "平台超管权限不得被覆盖");
            assertBizOk(asToken(platformToken, DEFAULT_TENANT_ID).get(TENANT_PATH));

            // 同租户正向对照：正常用户可被分配目标角色
            Response assigned = asToken(tenant1Token, tenantId1)
                .contentType(ContentType.JSON)
                .body(List.of(normalUserId))
                .post(ROLE_PATH + "/" + targetRoleId + "/user");
            assertBizOk(assigned);
            Assertions.assertTrue(roleUserIds(tenant1Token, tenantId1, targetRoleId)
                .contains(normalUserId), "同租户用户应被成功分配目标角色");
        } finally {
            cleanupPlatformSide();
            if (tenantId1 != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId1);
            }
            if (tenantId2 != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId2);
            }
            if (packageId1 != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId1);
            }
            if (packageId2 != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId2);
            }
            log.info("角色侧越权用例资源：targetRole={}, initRole={}, user={}", targetRoleId,
                initRoleId, normalUserId);
        }
    }

    private Set<String> rolesOf(Response info) {
        List<String> roles = info.jsonPath().getList("data.roles", String.class);
        return roles == null ? Set.of() : new HashSet<>(roles);
    }

    private List<Long> roleUserIds(String token, Long tenantId, Long roleId) {
        Response response = asToken(token, tenantId).get(ROLE_PATH + "/" + roleId + "/user/id");
        assertBizOk(response);
        List<Object> ids = response.jsonPath().getList("data");
        return ids == null
            ? List.of()
            : ids.stream().map(id -> Long.valueOf(String.valueOf(id))).toList();
    }

    private Long createTenantUser(String token, Long tenantId, Long deptId, String username,
        Long initRoleId) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("nickname", "QA-VPE-RA");
        body.put("password", encryptByRsa("QaVpeRa1" + System.currentTimeMillis()));
        body.put("gender", 1);
        body.put("deptId", deptId);
        body.put("roleIds", List.of(initRoleId));
        Response response = asToken(token, tenantId).contentType(ContentType.JSON)
            .body(body)
            .post(USER_PATH);
        assertBizOk(response);
        return response.jsonPath().getLong("data.id");
    }

    /**
     * 构造自定义数据权限请求体（仅部门维度，不绑定规则与字段）。
     *
     * @param deptIds
     *            部门 ID 列表
     * @return 请求体
     */
    private static Map<String, Object> dataPermissionBody(List<Long> deptIds) {
        Map<String, Object> body = new HashMap<>();
        body.put("dataScope", 5);
        body.put("deptIds", deptIds);
        body.put("deptCheckStrictly", false);
        body.put("ruleIds", List.of());
        body.put("fields", List.of());
        return body;
    }

    /**
     * 读取角色详情并断言数据范围仍为服务端默认值「仅本人」，且未建立部门关联。
     *
     * @param roleId
     *            角色 ID
     * @param stage
     *            断言阶段
     */
    private void assertDataScopeIsDefault(Long roleId, String stage) {
        Response detail = givenAuth().get(ROLE_PATH + "/" + roleId);
        assertBizOk(detail);
        int actualScope = detail.jsonPath().getInt("data.dataScope");
        Assertions.assertEquals(4, actualScope, stage + "后基础接口不得改变数据范围，期望默认值 4（仅本人）");
        List<Object> deptIds = detail.jsonPath().getList("data.deptIds");
        Assertions.assertTrue(deptIds == null || deptIds.isEmpty(), stage + "后基础接口不得建立部门关联，实际 "
            + deptIds);
    }

    /**
     * 按编码查角色 ID（GET /system/role/list），用于定位内置角色。
     *
     * @param code
     *            角色编码
     * @return 角色 ID
     */
    private Long findRoleIdByCode(String code) {
        Response response = givenAuth().get(ROLE_PATH + "/list");
        assertBizOk(response);
        List<Map<String, Object>> roles = response.jsonPath().getList("data");
        Long roleId = roles.stream()
            .filter(role -> code.equals(role.get("code")))
            .map(role -> Long.valueOf(String.valueOf(role.get("id"))))
            .findFirst()
            .orElse(null);
        Assertions.assertNotNull(roleId, "内置角色应存在: " + code);
        return roleId;
    }

    /**
     * 断言业务失败：HTTP 200 且业务码非 0，提示包含指定片段。
     *
     * @param response
     *            待断言响应
     * @param stage
     *            断言阶段描述
     * @param expectedFragment
     *            期望出现在提示中的片段
     */
    private static void assertBizRejected(Response response, String stage,
        String expectedFragment) {
        Assertions.assertEquals(200, response.statusCode(), stage + "：业务失败仍应 HTTP 200，实际 "
            + response.statusCode() + "，响应体：" + sanitize(response.getBody().asString()));
        String code = response.jsonPath().getString("code");
        Assertions.assertNotEquals("0", code, stage + "：期望业务拒绝，实际成功，响应体：" + sanitize(response
            .getBody().asString()));
        String message = response.jsonPath().getString("msg");
        Assertions.assertTrue(message != null && message.contains(expectedFragment),
            stage + "：期望提示包含「"
                + expectedFragment + "」，实际 " + message);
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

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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户数据范围 HTTP 用例。
 *
 * <p>
 * 以部门数据范围的操作人验证：越界用户不可读、不可改、不可重置密码、不可分配角色、不可删除；
 * 角色成员分页与关联用户 ID 不泄露范围外用户，越界解绑整批拒绝；目标部门越界时新增与修改被拒绝；
 * 角色侧解绑后旧令牌不再携带被撤销的权限。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag("api")
class UserDataScopeApiTest extends L3FixtureSupport {

    private static final Long TIANJIN_DEPT_ID = 547887852587843590L;
    private static final Long SICHUAN_DEPT_ID = 547887852587843597L;
    private static final int DEPT_SCOPE = 3;
    private static final String PASSWORD = "QaData1" + System.nanoTime();
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);
    private static final List<Long> SCOPE_MENU_IDS = List.of(1000L, 1010L, 1011L, 1012L, 1013L,
        1014L, 1015L, 1017L, 1018L, 1019L, 1030L, 1031L, 1037L, 1038L);

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdRoleIds = new ArrayList<>();
    private Long actorRoleId;
    private Long noopRoleId;
    private Long actorUserId;
    private Long inScopeUserId;
    private Long outScopeUserId;
    private String actorUsername;

    @BeforeEach
    void setUpFixtures() {
        loginAsDefaultAdmin();
        actorRoleId = this.trackRole("qa_scope_role_" + SUFFIX, "qa_scope_" + SUFFIX);
        execMysql("UPDATE sys_role SET data_scope = " + DEPT_SCOPE + " WHERE id = " + actorRoleId);
        updateRolePermission(actorRoleId, SCOPE_MENU_IDS);
        noopRoleId = this.trackRole("qa_noop_role_" + SUFFIX, "qa_noop_" + SUFFIX);
        actorUsername = "qa_scope_actor_" + SUFFIX;
        actorUserId = this.trackUser(actorUsername, TIANJIN_DEPT_ID, List.of(actorRoleId));
        inScopeUserId =
            this.trackUser("qa_scope_in_" + SUFFIX, TIANJIN_DEPT_ID, List.of(noopRoleId));
        outScopeUserId = this.trackUser("qa_scope_out_" + SUFFIX, SICHUAN_DEPT_ID, List
            .of(noopRoleId));
    }

    @AfterEach
    void cleanUpFixtures() {
        loginAsDefaultAdmin();
        if (!createdUserIds.isEmpty()) {
            deleteQuietly(USER_PATH, Map.of("ids", createdUserIds));
        }
        if (!createdRoleIds.isEmpty()) {
            deleteQuietly(ROLE_PATH, Map.of("ids", createdRoleIds));
        }
    }

    @Test
    void actorCannotReadOrWriteOutOfScopeUser() {
        String token = login(actorUsername, PASSWORD);

        Response detail = asToken(token).get(USER_PATH + "/" + outScopeUserId);
        Assertions.assertEquals(200, detail.statusCode());
        Assertions.assertNull(detail.jsonPath().get("data"), "范围外用户详情不得返回数据");
        Response listed = asToken(token).get(USER_PATH + "/list?page=1&size=100");
        assertBizOk(listed);
        assertThat(listed.jsonPath().getList("data.id", Long.class))
            .as("列表只包含范围内用户")
            .contains(inScopeUserId)
            .doesNotContain(outScopeUserId);
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(this.userBody("qa_scope_out_" + SUFFIX, SICHUAN_DEPT_ID, noopRoleId))
            .put(USER_PATH + "/" + outScopeUserId), "用户不存在");
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(Map.of("newPassword", encryptByRsa("QaReset" + SUFFIX)))
            .patch(USER_PATH + "/" + outScopeUserId + "/password"), "用户不存在");
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(Map.of("roleIds", List.of(actorRoleId)))
            .patch(USER_PATH + "/" + outScopeUserId + "/role"), "用户不存在");
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(Map.of("ids", List.of(outScopeUserId)))
            .delete(USER_PATH), null);

        Assertions.assertEquals(0,
            queryMysqlInt("SELECT COUNT(*) FROM sys_user_role WHERE user_id = "
                + outScopeUserId + " AND role_id = " + actorRoleId),
            "越界分配不得落库");
        Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_user WHERE id = "
            + outScopeUserId + " AND deleted = 0"), "越界删除不得落库");
    }

    @Test
    void roleMemberEndpointsHideOutOfScopeUsersAndUnassignRefreshesSession() {
        assignUserRoles(outScopeUserId, List.of(actorRoleId));
        String token = login(actorUsername, PASSWORD);

        Response members = asToken(token).get(ROLE_PATH + "/" + actorRoleId
            + "/user?page=1&size=100");
        assertBizOk(members);
        assertThat(members.jsonPath().getList("data.list.userId", Long.class))
            .as("成员分页不得包含范围外用户")
            .contains(actorUserId)
            .doesNotContain(outScopeUserId);
        Response memberIds = asToken(token).get(ROLE_PATH + "/" + actorRoleId + "/user/id");
        assertBizOk(memberIds);
        assertThat(memberIds.jsonPath().getList("data", Long.class))
            .as("关联用户 ID 不得包含范围外用户")
            .doesNotContain(outScopeUserId);

        long outScopeAssociationId = queryMysqlLong("SELECT id FROM sys_user_role WHERE user_id = "
            + outScopeUserId + " AND role_id = " + actorRoleId);
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(List.of(outScopeAssociationId))
            .delete(ROLE_PATH + "/user"), "用户不存在");
        Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_user_role WHERE id = "
            + outScopeAssociationId), "越界解绑不得落库");

        long actorAssociationId = queryMysqlLong("SELECT id FROM sys_user_role WHERE user_id = "
            + actorUserId + " AND role_id = " + actorRoleId);
        Response unassigned = asToken(token).contentType(ContentType.JSON)
            .body(List.of(actorAssociationId))
            .delete(ROLE_PATH + "/user");
        assertBizOk(unassigned);
        Response afterUnassign = asToken(token).get(USER_PATH + "/list?page=1&size=100");
        Assertions.assertEquals(403, afterUnassign.statusCode(),
            "解绑后旧令牌不得继续携带被撤销的列表权限");
    }

    @Test
    void createAndUpdateMustStayWithinManageableDeptScope() {
        String token = login(actorUsername, PASSWORD);

        Response created = asToken(token).contentType(ContentType.JSON)
            .body(this.userBody("qa_scope_new_" + SUFFIX, TIANJIN_DEPT_ID, noopRoleId))
            .post(USER_PATH);
        assertBizOk(created);
        Long createdUserId = created.jsonPath().getLong("data.id");
        createdUserIds.add(createdUserId);

        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(this.userBody("qa_scope_new2_" + SUFFIX, SICHUAN_DEPT_ID, noopRoleId))
            .post(USER_PATH), "所选部门超出当前用户可管理的组织范围");
        this.assertRejected(asToken(token).contentType(ContentType.JSON)
            .body(this.userBody("qa_scope_new_" + SUFFIX, SICHUAN_DEPT_ID, noopRoleId))
            .put(USER_PATH + "/" + createdUserId), "所选部门超出当前用户可管理的组织范围");

        Response updated = asToken(token).contentType(ContentType.JSON)
            .body(this.userBody("qa_scope_new_" + SUFFIX, TIANJIN_DEPT_ID, noopRoleId))
            .put(USER_PATH + "/" + createdUserId);
        assertBizOk(updated);
        Response reset = asToken(token).contentType(ContentType.JSON)
            .body(Map.of("newPassword", encryptByRsa("QaReset" + SUFFIX)))
            .patch(USER_PATH + "/" + createdUserId + "/password");
        assertBizOk(reset);
    }

    private Long trackRole(String name, String code) {
        Long roleId = createRole(name, code);
        createdRoleIds.add(roleId);
        return roleId;
    }

    private Long trackUser(String username, Long deptId, List<Long> roleIds) {
        Long userId = createUser(username, username, PASSWORD, roleIds);
        execMysql("UPDATE sys_user SET dept_id = " + deptId + " WHERE id = " + userId);
        createdUserIds.add(userId);
        return userId;
    }

    private Map<String, Object> userBody(String username, Long deptId, Long roleId) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("nickname", username);
        body.put("password", encryptByRsa(PASSWORD));
        body.put("gender", 1);
        body.put("deptId", deptId);
        body.put("roleIds", List.of(roleId));
        body.put("status", 1);
        return body;
    }

    private void assertRejected(Response response, String expectedMessage) {
        Assertions.assertEquals(200, response.statusCode(), "业务拒绝应以 HTTP 200 返回");
        Assertions.assertNotEquals("0", response.jsonPath().getString("code"), "请求应被拒绝");
        if (expectedMessage != null) {
            assertThat(response.jsonPath().getString("msg")).contains(expectedMessage);
        }
    }
}

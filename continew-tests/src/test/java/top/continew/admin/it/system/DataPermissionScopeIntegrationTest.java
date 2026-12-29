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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.resp.user.UserDetailResp;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 数据权限范围、多角色并集与 Mapper 拦截边界集成测试。
 *
 * <p>
 * 覆盖 DEPT_AND_CHILD 子树、CUSTOM 角色部门子查询、多角色并集、带表别名的联表分页查询
 * （selectUserPage）与标注 {@link top.continew.starter.extension.datapermission.annotation.DataPermission}
 * 的单条删除。selectById/selectCount 等未标注数据权限的
 * 方法单独断言其未被过滤，作为框架拦截范围缺口记录，不视为已保护。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataPermissionScopeIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long SEEDED_ROOT_DEPT_ID = 1L;
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);
    private static final Long PARENT_DEPT_ID = 880000000000000000L + System
        .nanoTime() % 100000000000000000L;
    private static final Long CHILD_DEPT_ID = PARENT_DEPT_ID + 1;
    private static final String PARENT_ROLE_CODE = "qa_pd_" + SUFFIX;
    private static final String CUSTOM_ROLE_CODE = "qa_cd_" + SUFFIX;
    private static final String SELF_ROLE_CODE = "qa_sd_" + SUFFIX;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long parentUserId;
    private Long childUserId;
    private Long rootUserId;
    private Long parentRoleId;
    private Long customRoleId;
    private Long selfRoleId;
    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUp() {
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        insertDept(PARENT_DEPT_ID, SEEDED_ROOT_DEPT_ID, "0," + SEEDED_ROOT_DEPT_ID);
        insertDept(CHILD_DEPT_ID, PARENT_DEPT_ID,
            "0," + SEEDED_ROOT_DEPT_ID + "," + PARENT_DEPT_ID);
        parentUserId = insertUser("qa_ds_parent_" + SUFFIX, PARENT_DEPT_ID, 1L);
        childUserId = insertUser("qa_ds_child_" + SUFFIX, CHILD_DEPT_ID, 1L);
        rootUserId = insertUser("qa_ds_root_" + SUFFIX, SEEDED_ROOT_DEPT_ID, 1L);
        parentRoleId = insertRole(PARENT_ROLE_CODE, DataScopeEnum.DEPT_AND_CHILD);
        customRoleId = insertRole(CUSTOM_ROLE_CODE, DataScopeEnum.CUSTOM);
        selfRoleId = insertRole(SELF_ROLE_CODE, DataScopeEnum.SELF);
        jdbcTemplate.update("INSERT INTO sys_role_dept (role_id, dept_id) VALUES (?, ?)",
            customRoleId, CHILD_DEPT_ID);
    }

    @AfterEach
    void tearDown() {
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id IN (?, ?, ?)", parentUserId,
            childUserId, rootUserId);
        jdbcTemplate.update("DELETE FROM sys_user WHERE id IN (?, ?, ?)", parentUserId,
            childUserId, rootUserId);
        jdbcTemplate.update("DELETE FROM sys_role_dept WHERE role_id IN (?, ?, ?)", parentRoleId,
            customRoleId, selfRoleId);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id IN (?, ?, ?)", parentRoleId,
            customRoleId, selfRoleId);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?)", CHILD_DEPT_ID,
            PARENT_DEPT_ID);
    }

    @Test
    void deptAndChildScopeKeepsSubtreeRowsOnly() {
        loginWithRoles(parentUserId, PARENT_DEPT_ID,
            new RoleContext(parentRoleId, PARENT_ROLE_CODE, DataScopeEnum.DEPT_AND_CHILD));

        List<Long> visible = visibleUserIds();

        assertThat(visible).as("本部门与子部门行可见，根部门行不可见")
            .contains(parentUserId, childUserId)
            .doesNotContain(rootUserId);
    }

    @Test
    void customScopeUsesRoleDeptRowsOnly() {
        loginWithRoles(childUserId, CHILD_DEPT_ID,
            new RoleContext(customRoleId, CUSTOM_ROLE_CODE, DataScopeEnum.CUSTOM));

        List<Long> visible = visibleUserIds();

        assertThat(visible).as("自定义范围仅保留角色部门关联中的行")
            .contains(childUserId)
            .doesNotContain(parentUserId, rootUserId);
    }

    @Test
    void multipleRolesUnionSelfAndCustomScopes() {
        jdbcTemplate.update("UPDATE sys_user SET create_user = ? WHERE id = ?", rootUserId,
            rootUserId);
        loginWithRoles(rootUserId, SEEDED_ROOT_DEPT_ID, new RoleContext(selfRoleId, SELF_ROLE_CODE,
            DataScopeEnum.SELF),
            new RoleContext(customRoleId, CUSTOM_ROLE_CODE,
                DataScopeEnum.CUSTOM));

        List<Long> visible = visibleUserIds();

        assertThat(visible).as("多角色按并集合并：本人行与自定义部门行同时可见")
            .contains(rootUserId, childUserId)
            .doesNotContain(parentUserId);
    }

    @Test
    void joinedPageQueryFiltersByDeclaredTableAlias() {
        loginWithRoles(parentUserId, PARENT_DEPT_ID,
            new RoleContext(parentRoleId, PARENT_ROLE_CODE, DataScopeEnum.DEPT_AND_CHILD));

        Page<UserDO> page = new Page<>(1, 50);
        AtomicReference<List<UserDetailResp>> recordsRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID,
            () -> recordsRef.set(userMapper.selectUserPage(page, new QueryWrapper<>())
                .getRecords()));

        assertThat(recordsRef.get()).extracting(UserDetailResp::getId)
            .as("联表分页查询按 t1 别名应用数据范围，子树外行不可见")
            .contains(parentUserId, childUserId)
            .doesNotContain(rootUserId);
    }

    @Test
    void annotatedSingleDeleteRespectsScope() {
        loginWithRoles(parentUserId, PARENT_DEPT_ID,
            new RoleContext(parentRoleId, PARENT_ROLE_CODE, DataScopeEnum.DEPT_AND_CHILD));
        jdbcTemplate.update(
            "UPDATE sys_user SET update_user = 42, update_time = '2020-01-01 00:00:00' WHERE id = ?",
            childUserId);

        AtomicReference<Integer> inScopeDeletedRef = new AtomicReference<>();
        AtomicReference<Integer> outOfScopeDeletedRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> {
            inScopeDeletedRef.set(userMapper.deleteById(childUserId));
            outOfScopeDeletedRef.set(userMapper.deleteById(rootUserId));
        });

        assertThat(inScopeDeletedRef.get()).as("范围内单条删除生效").isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_user WHERE id = ?", Long.class, childUserId))
            .isEqualTo(childUserId);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT update_user FROM sys_user WHERE id = ?", Long.class, childUserId))
            .as("重写 deleteById 不走实体包装与删除自动填充，不刷新 update_user")
            .isEqualTo(42L);
        assertThat(jdbcTemplate.queryForObject(
            "SELECT update_time FROM sys_user WHERE id = ?", LocalDateTime.class, childUserId))
            .as("重写 deleteById 不走实体包装与删除自动填充，不刷新 update_time")
            .isEqualTo(LocalDateTime.of(2020, 1, 1, 0, 0, 0));
        assertThat(outOfScopeDeletedRef.get()).as("范围外单条删除被数据范围过滤").isZero();
        assertThat(jdbcTemplate.queryForObject(
            "SELECT deleted FROM sys_user WHERE id = ?", Long.class, rootUserId)).isZero();
    }

    /**
     * 已知缺口：selectById/selectCount 未标注数据权限，当前不经过拦截。Mapper 补齐标注后
     * 应改为断言范围外数据被过滤，届时启用本用例。
     */
    @Disabled("已知缺口：Mapper 补齐 @DataPermission 后改为断言范围外数据被过滤")
    @Test
    void knownGapUnannotatedIdentityReadsBypassInterceptor() {
        loginWithRoles(parentUserId, PARENT_DEPT_ID,
            new RoleContext(selfRoleId, SELF_ROLE_CODE, DataScopeEnum.SELF));

        AtomicReference<UserDO> byIdRef = new AtomicReference<>();
        AtomicReference<Long> countRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> {
            byIdRef.set(userMapper.selectById(rootUserId));
            countRef.set(userMapper.selectCount(null));
        });

        Long unfilteredCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND tenant_id = ?", Long.class,
            DEFAULT_TENANT_ID);
        assertThat(byIdRef.get()).as("selectById 未标注数据权限，当前不参与过滤").isNotNull();
        assertThat(countRef.get()).as("selectCount 未标注数据权限，与未过滤基线完全一致")
            .isEqualTo(unfilteredCount);
    }

    private List<Long> visibleUserIds() {
        AtomicReference<List<Long>> idsRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> idsRef.set(userMapper.selectList(null)
            .stream()
            .map(UserDO::getId)
            .toList()));
        return idsRef.get();
    }

    private void loginWithRoles(Long userId, Long deptId, RoleContext... roles) {
        StpUtil.login(userId);
        UserContext context = new UserContext();
        context.setId(userId);
        context.setUsername("qa_ds_" + userId);
        context.setDeptId(deptId);
        context.setTenantId(DEFAULT_TENANT_ID);
        context.setRoles(Set.of(roles));
        UserContextHolder.setContext(context, false);
    }

    private void insertDept(Long id, Long parentId, String ancestors) {
        jdbcTemplate.update("INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, "
            + "is_system, create_user, create_time, deleted, tenant_id) "
            + "VALUES (?, ?, ?, ?, 999, 1, b'0', 1, NOW(), 0, ?)", id, "qa_dn_" + SUFFIX,
            parentId, ancestors, DEFAULT_TENANT_ID);
    }

    private Long insertUser(String username, Long deptId, Long createUser) {
        jdbcTemplate.update("INSERT INTO sys_user (username, nickname, gender, status, is_system, "
            + "dept_id, create_user, create_time, deleted, tenant_id) "
            + "VALUES (?, ?, 0, 1, b'0', ?, ?, NOW(), 0, ?)", username, "qa_un_" + SUFFIX,
            deptId, createUser, DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE username = ?", Long.class,
            username);
    }

    private Long insertRole(String code, DataScopeEnum dataScope) {
        jdbcTemplate.update("INSERT INTO sys_role (name, code, data_scope, sort, is_system, "
            + "create_user, create_time, deleted, tenant_id) VALUES (?, ?, ?, 999, b'0', 1, NOW(), "
            + "0, ?)", "qa_rn_" + code, code, dataScope.getValue(), DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_role WHERE code = ?", Long.class,
            code);
    }
}

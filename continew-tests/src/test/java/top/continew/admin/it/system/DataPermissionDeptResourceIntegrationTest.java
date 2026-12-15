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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 部门资源数据范围集成测试
 *
 * <p>
 * 验证部门资源以 {@code sys_dept.id} 作为组织范围列：SELF/DEPT 只保留本部门，
 * DEPT_AND_CHILD 包含完整子树，CUSTOM 取 {@code sys_role_dept} 配置。目标组织域与
 * 影响集枚举使用的内部查询不参与数据范围过滤，但仍须保持租户边界。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class DataPermissionDeptResourceIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long OTHER_TENANT_ID = 1L;
    private static final Long OPERATOR_ID = 990000000000020001L;
    private static final Long PROBE_BASE_ID = 990000000000020100L
        + (System.nanoTime() % 1000000000000L);
    private static final String PROBE_ROLE_CODE = "qa_dpr_" + System.nanoTime() % 100000000L;

    @Autowired
    private DeptMapper deptMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final Long parentId = PROBE_BASE_ID;
    private final Long childId = PROBE_BASE_ID + 1;
    private final Long siblingId = PROBE_BASE_ID + 2;
    private final Long otherTenantId = PROBE_BASE_ID + 3;
    private final Long otherDeptId = PROBE_BASE_ID + 4;

    private SaTokenContext originalSaTokenContext;
    private Long roleId;

    @BeforeEach
    void setUpLoginContext() {
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(OPERATOR_ID);
    }

    @AfterEach
    void removeProbeData() {
        StpUtil.logout(OPERATOR_ID);
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM sys_role_dept WHERE role_id IN "
            + "(SELECT id FROM sys_role WHERE code = ?)", PROBE_ROLE_CODE);
        jdbcTemplate.update("DELETE FROM sys_role WHERE code = ?", PROBE_ROLE_CODE);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?, ?, ?, ?)", parentId, childId,
            siblingId, otherTenantId, otherDeptId);
        roleId = null;
    }

    @Test
    void deptScopeShouldOnlyReadOwnDeptRow() {
        this.insertProbeData();
        this.setUpContext(DataScopeEnum.DEPT, parentId);

        List<DeptDO> visible = this.selectVisible();

        assertThat(visible).extracting(DeptDO::getId).containsExactly(parentId);
    }

    @Test
    void selfScopeShouldOnlyReadOwnDeptRow() {
        this.insertProbeData();
        this.setUpContext(DataScopeEnum.SELF, parentId);

        List<DeptDO> visible = this.selectVisible();

        assertThat(visible).extracting(DeptDO::getId).containsExactly(parentId);
    }

    @Test
    void deptAndChildShouldReadWholeSubtree() {
        this.insertProbeData();
        this.setUpContext(DataScopeEnum.DEPT_AND_CHILD, parentId);

        List<DeptDO> visible = this.selectVisible();

        assertThat(visible).extracting(DeptDO::getId).containsExactlyInAnyOrder(parentId, childId);
    }

    @Test
    void customScopeShouldReadConfiguredDeptOnly() {
        this.insertProbeData();
        this.insertRole(DataScopeEnum.CUSTOM, childId);
        this.setUpContext(DataScopeEnum.CUSTOM, parentId);

        List<DeptDO> visible = this.selectVisible();

        assertThat(visible).extracting(DeptDO::getId).containsExactly(childId);
    }

    @Test
    void scopedLockingQueryShouldKeepDeptScope() {
        this.insertProbeData();
        this.setUpContext(DataScopeEnum.DEPT, parentId);

        List<DeptDO> visible = this.selectVisibleForUpdate();

        assertThat(visible).extracting(DeptDO::getId).containsExactly(parentId);
    }

    @Test
    void scopedLockingQueryShouldKeepCustomScope() {
        this.insertProbeData();
        this.insertRole(DataScopeEnum.CUSTOM, childId);
        this.setUpContext(DataScopeEnum.CUSTOM, parentId);

        List<DeptDO> visible = this.selectVisibleForUpdate();

        assertThat(visible).extracting(DeptDO::getId).containsExactly(childId);
    }

    @Test
    void internalQueriesShouldKeepTenantBoundaryWithoutDataScope() {
        this.insertProbeData();
        this.setUpContext(DataScopeEnum.DEPT, parentId);

        AtomicReference<List<DeptDO>> visibleRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> visibleRef.set(deptMapper
            .selectAllInternal()));

        assertThat(visibleRef.get()).extracting(DeptDO::getId)
            .contains(parentId, childId, siblingId)
            .doesNotContain(otherTenantId);
    }

    private List<DeptDO> selectVisible() {
        AtomicReference<List<DeptDO>> visibleRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> visibleRef.set(deptMapper.selectList(null)));
        return visibleRef.get();
    }

    private List<DeptDO> selectVisibleForUpdate() {
        AtomicReference<List<DeptDO>> visibleRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> visibleRef.set(deptMapper
            .selectByIdsForUpdateScoped(List.of(parentId, childId, siblingId))));
        return visibleRef.get();
    }

    private void insertProbeData() {
        this.insertDept(parentId, "qa_dpr_parent_" + (System.nanoTime() % 100000000000L), 0L, "0",
            DEFAULT_TENANT_ID);
        this.insertDept(childId, "qa_dpr_child_" + (System.nanoTime() % 100000000000L), parentId,
            "0," + parentId,
            DEFAULT_TENANT_ID);
        this.insertDept(siblingId, "qa_dpr_sibling_" + (System.nanoTime() % 100000000000L), 0L, "0",
            DEFAULT_TENANT_ID);
        this.insertDept(otherTenantId, "qa_dpr_other_" + (System.nanoTime() % 100000000000L), 0L,
            "0",
            OTHER_TENANT_ID);
        this.insertDept(otherDeptId, "qa_dpr_role_" + (System.nanoTime() % 100000000000L), 0L,
            "0",
            DEFAULT_TENANT_ID);
    }

    private void insertDept(Long id, String name, Long parentId, String ancestors, Long tenantId) {
        jdbcTemplate.update(
            "INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, is_system, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, ?, ?, 999, 1, b'0', 1, NOW(), 0, ?)",
            id, name, parentId, ancestors, tenantId);
    }

    private void insertRole(DataScopeEnum dataScope, Long deptId) {
        jdbcTemplate.update(
            "INSERT INTO sys_role (name, code, data_scope, sort, is_system, create_user, "
                + "create_time, deleted, tenant_id) VALUES (?, ?, ?, 999, b'0', 1, NOW(), 0, 0)",
            "qa_rn_" + System.nanoTime(), PROBE_ROLE_CODE, dataScope.getValue());
        roleId = jdbcTemplate.queryForObject("SELECT id FROM sys_role WHERE code = ?",
            Long.class, PROBE_ROLE_CODE);
        jdbcTemplate.update("INSERT INTO sys_role_dept (role_id, dept_id) VALUES (?, ?)", roleId,
            deptId);
    }

    private void setUpContext(DataScopeEnum dataScope, Long deptId) {
        if (roleId == null) {
            // 非自定义范围不应读取 sys_role_dept，把关联指到另一部门以区分数据来源
            this.insertRole(dataScope,
                DataScopeEnum.CUSTOM.equals(dataScope) ? deptId : otherDeptId);
        }
        UserContext context = new UserContext();
        context.setId(OPERATOR_ID);
        context.setUsername("qa_dpr_operator");
        context.setDeptId(deptId);
        context.setRoles(Set.of(new RoleContext(roleId, PROBE_ROLE_CODE, dataScope)));
        UserContextHolder.setContext(context, false);
    }
}

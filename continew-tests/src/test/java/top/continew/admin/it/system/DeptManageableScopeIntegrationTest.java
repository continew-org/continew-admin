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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.service.DeptService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * 用户可管理部门范围集成测试
 *
 * <p>
 * 覆盖部门校验对各数据范围的判定：本部门、本部门及下级、自定义部门、全部数据、超级管理员，
 * 以及目标部门不存在时即使超级管理员也拒绝。使用种子部门与种子自定义角色，避免写入探针数据。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class DeptManageableScopeIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long OPERATOR_ID = 1L;
    private static final Long ROOT_DEPT_ID = 1L;
    private static final Long TIANJIN_DEPT_ID = 547887852587843590L;
    private static final Long TEST_DEPT_ID = 547887852587843593L;
    private static final Long SICHUAN_DEPT_ID = 547887852587843597L;
    private static final Long CUSTOM_ROLE_ID = 547888897925840927L;
    private static final Long MISSING_DEPT_ID = 990000000000000099L;
    private static final Long DISABLED_DEPT_ID = 990000000000000098L;

    @Autowired
    private DeptService deptService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUpLoginContext() {
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(OPERATOR_ID);
    }

    @AfterEach
    void tearDownLoginContext() {
        StpUtil.logout(OPERATOR_ID);
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id = ?", DISABLED_DEPT_ID);
    }

    @Test
    void deptScopeShouldOnlyManageOwnDept() {
        setUpContext(DataScopeEnum.DEPT, ROOT_DEPT_ID);

        this.checkAndExpectDenied(TEST_DEPT_ID);
        this.checkAndExpectAllowed(ROOT_DEPT_ID);
    }

    @Test
    void deptAndChildScopeShouldManageDescendant() {
        setUpContext(DataScopeEnum.DEPT_AND_CHILD, TIANJIN_DEPT_ID);

        this.checkAndExpectAllowed(TEST_DEPT_ID);
        this.checkAndExpectDenied(SICHUAN_DEPT_ID);
    }

    @Test
    void selfScopeShouldOnlyManageOwnDept() {
        setUpContext(DataScopeEnum.SELF, ROOT_DEPT_ID);

        this.checkAndExpectDenied(TEST_DEPT_ID);
        this.checkAndExpectAllowed(ROOT_DEPT_ID);
    }

    @Test
    void customScopeShouldManageConfiguredDeptOnly() {
        setUpContext(DataScopeEnum.CUSTOM, ROOT_DEPT_ID);

        this.checkAndExpectAllowed(TEST_DEPT_ID);
        this.checkAndExpectDenied(SICHUAN_DEPT_ID);
    }

    @Test
    void allScopeShouldManageAnyExistingDept() {
        setUpContext(DataScopeEnum.ALL, ROOT_DEPT_ID);

        this.checkAndExpectAllowed(SICHUAN_DEPT_ID);
    }

    @Test
    void superAdminShouldManageAnyExistingDept() {
        this.setUpContext(DataScopeEnum.DEPT, ROOT_DEPT_ID, "super_admin");

        this.checkAndExpectAllowed(SICHUAN_DEPT_ID);
        this.checkAndExpectDenied(MISSING_DEPT_ID, "所选部门不存在、已删除或不属于当前租户");
    }

    @Test
    void deptScopeTargetTreeShouldMarkAncestorsAsNavigationOnly() {
        setUpContext(DataScopeEnum.DEPT, TEST_DEPT_ID);

        List<DeptResp> tree = this.loadTree(() -> deptService
            .listManageableDeptTree(DataResourceConstants.USER));

        assertThat(this.findDept(tree, TEST_DEPT_ID).getNavigationOnly()).isNotEqualTo(true);
        assertThat(this.findDept(tree, TIANJIN_DEPT_ID).getNavigationOnly()).isTrue();
        assertThat(this.findDept(tree, ROOT_DEPT_ID).getNavigationOnly()).isTrue();
        assertThat(this.findDept(tree, SICHUAN_DEPT_ID)).isNull();
    }

    @Test
    void allScopeTargetTreeShouldSelectEveryNode() {
        setUpContext(DataScopeEnum.ALL, ROOT_DEPT_ID);

        List<DeptResp> tree = this.loadTree(() -> deptService
            .listManageableDeptTree(DataResourceConstants.USER));

        assertThat(this.findDept(tree, ROOT_DEPT_ID).getNavigationOnly()).isNull();
        assertThat(this.findDept(tree, TIANJIN_DEPT_ID).getNavigationOnly()).isNull();
        assertThat(this.findDept(tree, SICHUAN_DEPT_ID).getNavigationOnly()).isNull();
    }

    @Test
    void roleConfigTreeShouldIgnoreOperatorScope() {
        setUpContext(DataScopeEnum.DEPT, TEST_DEPT_ID);

        List<DeptResp> tree = this.loadTree(() -> deptService.listTenantDeptTree());

        assertThat(this.findDept(tree, ROOT_DEPT_ID).getNavigationOnly()).isNull();
        assertThat(this.findDept(tree, TIANJIN_DEPT_ID).getNavigationOnly()).isNull();
        assertThat(this.findDept(tree, SICHUAN_DEPT_ID).getNavigationOnly()).isNull();
        assertThat(this.findDept(tree, TEST_DEPT_ID).getNavigationOnly()).isNull();
    }

    @Test
    void allScopeTreeWithoutDeptShouldFailClosed() {
        setUpContext(DataScopeEnum.ALL, null);

        assertThatThrownBy(() -> this.loadTree(() -> deptService
            .listManageableDeptTree(DataResourceConstants.USER)))
            .isInstanceOf(BusinessException.class)
            .hasMessage("用户上下文缺失或损坏");
    }

    @Test
    void treeShouldRejectUnavailableResource() {
        setUpContext(DataScopeEnum.DEPT, ROOT_DEPT_ID);

        assertThatThrownBy(() -> this.loadTree(() -> deptService
            .listManageableDeptTree("system.unknown")))
            .isInstanceOf(BusinessException.class)
            .hasMessage("数据资源不存在或已停用：system.unknown");
    }

    @Test
    void disabledTargetDeptShouldBeRejected() {
        this.insertDisabledDept();
        setUpContext(DataScopeEnum.ALL, ROOT_DEPT_ID);

        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> deptService
            .checkManageableDepts(List.of(DISABLED_DEPT_ID), DataResourceConstants.USER)))
            .isInstanceOf(BusinessException.class)
            .hasMessage("目标部门已禁用，请选择启用状态的部门");
    }

    private void insertDisabledDept() {
        jdbcTemplate.update(
            "INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, is_system, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, ?, ?, 999, 2, b'0', 1, NOW(), 0, 0)",
            DISABLED_DEPT_ID, "qa_disabled_" + System.nanoTime(), ROOT_DEPT_ID, "0,"
                + ROOT_DEPT_ID);
    }

    private List<DeptResp> loadTree(Supplier<List<DeptResp>> loader) {
        AtomicReference<List<DeptResp>> treeRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> treeRef.set(loader.get()));
        return treeRef.get();
    }

    private DeptResp findDept(List<DeptResp> nodes, Long deptId) {
        for (DeptResp node : nodes) {
            if (deptId.equals(node.getId())) {
                return node;
            }
            DeptResp found = this.findDept(node.getChildren() == null
                ? List.of()
                : node.getChildren(), deptId);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private void checkAndExpectAllowed(Long deptId) {
        assertThatCode(() -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> deptService
            .checkManageableDepts(List.of(deptId), DataResourceConstants.USER)))
            .doesNotThrowAnyException();
    }

    private void checkAndExpectDenied(Long deptId) {
        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> deptService
            .checkManageableDepts(List.of(deptId), DataResourceConstants.USER)))
            .isInstanceOf(BusinessException.class);
    }

    private void checkAndExpectDenied(Long deptId, String message) {
        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> deptService
            .checkManageableDepts(List.of(deptId), DataResourceConstants.USER)))
            .isInstanceOf(BusinessException.class)
            .hasMessage(message);
    }

    private void setUpContext(DataScopeEnum dataScope, Long deptId) {
        this.setUpContext(dataScope, deptId, "qa_dept_scope");
    }

    private void setUpContext(DataScopeEnum dataScope, Long deptId, String roleCode) {
        UserContext context = new UserContext();
        context.setId(OPERATOR_ID);
        context.setUsername("admin");
        context.setDeptId(deptId);
        context.setRoles(Set.of(new RoleContext(CUSTOM_ROLE_ID, roleCode, dataScope)));
        UserContextHolder.setContext(context, false);
    }
}

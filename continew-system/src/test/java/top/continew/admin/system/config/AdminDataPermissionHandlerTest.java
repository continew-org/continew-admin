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

package top.continew.admin.system.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataRuleDO;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.datapermission.annotation.DataPermission;
import top.continew.starter.extension.datapermission.enums.DataScope;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.datapermission.model.RoleData;
import top.continew.starter.extension.datapermission.model.UserData;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.sql.DataSource;

/**
 * 数据权限处理器测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AdminDataPermissionHandlerTest {

    private static final String MAPPED_STATEMENT_ID =
        TestMapper.class.getName() + ".selectList";
    private static final String DEPT_MAPPED_STATEMENT_ID =
        TestMapper.class.getName() + ".selectDeptList";

    private DataResourceService dataResourceService;
    private DataRuleService dataRuleService;
    private DataRuleSqlBuilder dataRuleSqlBuilder;
    private DataPermissionUserDataProvider provider;
    private AdminDataPermissionHandler handler;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<UserContextHolder> userContextHolder;

    @BeforeEach
    void setUp() {
        provider = mock(DataPermissionUserDataProvider.class);
        when(provider.isFilter()).thenReturn(true);
        when(provider.getUserData()).thenReturn(new UserData(1L, 1L, Set.of(new RoleData(1L,
            DataScope.SELF))));
        dataResourceService = mock(DataResourceService.class);
        dataRuleService = mock(DataRuleService.class);
        dataRuleSqlBuilder = mock(DataRuleSqlBuilder.class);
        handler = new AdminDataPermissionHandler(provider, dataResourceService, dataRuleService,
            dataRuleSqlBuilder);
        stpUtil = mockStatic(StpUtil.class);
        userContextHolder = mockStatic(UserContextHolder.class);
    }

    @AfterEach
    void tearDown() {
        stpUtil.close();
        userContextHolder.close();
    }

    @Test
    void shouldRejectWhenNotLogin() throws Exception {
        stpUtil.when(StpUtil::isLogin).thenReturn(false);
        Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldNotFilterSignedRequest() throws Exception {
        try (MockedStatic<SaHolder> saHolder = mockStatic(SaHolder.class)) {
            SaRequest request = mock(SaRequest.class);
            when(request.getParamNames()).thenReturn(Set.of("sign"));
            saHolder.when(SaHolder::getRequest).thenReturn(request);
            Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

            assertSame(where, handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
            verifyNoInteractions(dataResourceService, dataRuleService, dataRuleSqlBuilder);
        }
    }

    @Test
    void shouldRejectWhenContextMissing() {
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(null);

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(null, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldRejectWhenContextCorrupted() {
        UserContext context = context(false, false, new RoleContext(1L, "role", null));
        stubLogin(context);

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(null, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldRejectOrdinaryUserWithoutRoleContext() {
        UserContext context = mock(UserContext.class);
        when(context.getId()).thenReturn(1L);
        when(context.isSuperAdmin()).thenReturn(false);
        when(context.getRoles()).thenReturn(null);
        stubLogin(context);

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(null, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldNotFilterForSuperAdminWithoutRoleContext() throws Exception {
        UserContext context = mock(UserContext.class);
        when(context.getId()).thenReturn(1L);
        when(context.isSuperAdmin()).thenReturn(true);
        when(context.getRoles()).thenReturn(null);
        stubLogin(context);
        Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

        assertSame(where, handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldRejectWhenResourceMissing() {
        stubLogin(context(false, false, new RoleContext(1L, "role", DataScopeEnum.ALL)));
        when(dataResourceService.getByKey("system.user")).thenReturn(null);

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(null, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldNotFilterForSuperAdmin() throws Exception {
        stubLogin(context(true, false));
        Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

        assertSame(where, handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldNotFilterForExemptTenantAdmin() throws Exception {
        stubLogin(context(false, true, new RoleContext(1L, "admin", DataScopeEnum.SELF)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(true));
        Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

        assertSame(where, handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldDenyTenantAdminWithoutRules() {
        stubLogin(context(false, true, new RoleContext(1L, "admin", DataScopeEnum.SELF)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());

        Expression expression = handler.getSqlSegment(null, MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("1 = 0"));
    }

    @Test
    void shouldApplyRulesAndIgnoreRoleScopeForTenantAdmin() {
        stubLogin(context(false, true, new RoleContext(1L, "admin", DataScopeEnum.SELF)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        stubRules();

        Expression expression = handler.getSqlSegment(null, MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("dept_id = 7"));
    }

    @Test
    void shouldApplyAllDataScopeWithoutBuildingRules() throws Exception {
        stubLogin(context(false, false, new RoleContext(1L, "role", DataScopeEnum.ALL)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        Expression where = CCJSqlParserUtil.parseCondExpression("dept_id = 1");

        assertSame(where, handler.getSqlSegment(where, MAPPED_STATEMENT_ID));
        verifyNoInteractions(dataRuleService, dataRuleSqlBuilder);
    }

    @Test
    void shouldDenyAllForOrdinaryUserWithoutRoles() {
        stubLogin(context(false, false));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));

        Expression expression = handler.getSqlSegment(null, MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("1 = 0"));
        verifyNoInteractions(dataRuleService, dataRuleSqlBuilder);
    }

    @Test
    void shouldFailCloseWhenRuleCannotBeBuilt() {
        stubLogin(context(false, false, new RoleContext(1L, "role", DataScopeEnum.SELF)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(10L);
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of(rule));
        when(dataRuleService.mapConditions(any())).thenReturn(Map.of());
        when(dataRuleSqlBuilder.build(any(), any(), any(), any()))
            .thenThrow(new DataPermissionException("broken rule"));

        assertThrows(DataPermissionException.class,
            () -> handler.getSqlSegment(null, MAPPED_STATEMENT_ID));
    }

    @Test
    void shouldUnionLegacyScopeWithRulesForOrdinaryUser() {
        stubLogin(context(false, false, new RoleContext(1L, "role", DataScopeEnum.SELF)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        stubRules();

        Expression expression = handler.getSqlSegment(null, MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("dept_id = 7"));
        assertTrue(expression.toString().contains(" OR "));
    }

    @Test
    void shouldMapSelfScopeToDeptForDeptResource() {
        UserContext context = context(false, false, new RoleContext(1L, "role",
            DataScopeEnum.SELF));
        when(context.getDeptId()).thenReturn(1L);
        stubLogin(context);
        when(dataResourceService.getByKey("system.dept")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());

        Expression expression = handler.getSqlSegment(null, DEPT_MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("id = 1"));
        assertFalse(expression.toString().contains("create_user"));
    }

    @Test
    void shouldBuildDeptCustomScopeWithDeptIdSubquery() {
        when(provider.getUserData()).thenReturn(new UserData(1L, 1L, Set.of(new RoleData(1L,
            DataScope.CUSTOM))));
        UserContext context = context(false, false, new RoleContext(1L, "role",
            DataScopeEnum.CUSTOM));
        when(context.getDeptId()).thenReturn(1L);
        stubLogin(context);
        when(dataResourceService.getByKey("system.dept")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());

        Expression expression = handler.getSqlSegment(null, DEPT_MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("SELECT dept_id FROM sys_role_dept"));
        assertFalse(expression.toString().contains("SELECT id FROM sys_role_dept"));
    }

    @Test
    void shouldDenyTenantAdminWithAllScopeAndNoRules() {
        stubLogin(context(false, true, new RoleContext(1L, "admin", DataScopeEnum.ALL)));
        when(dataResourceService.getByKey("system.user")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());

        Expression expression = handler.getSqlSegment(null, MAPPED_STATEMENT_ID);

        assertTrue(expression.toString().contains("1 = 0"));
    }

    @Test
    void shouldUnionCustomAndRoleScopeForDeptResource() {
        when(provider.getUserData()).thenReturn(new UserData(1L, 11L, Set.of(new RoleData(1L,
            DataScope.CUSTOM), new RoleData(2L, DataScope.SELF))));
        UserContext context =
            context(false, false, new RoleContext(1L, "custom", DataScopeEnum.CUSTOM),
                new RoleContext(2L, "self", DataScopeEnum.SELF));
        when(context.getDeptId()).thenReturn(11L);
        stubLogin(context);
        when(dataResourceService.getByKey("system.dept")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());

        Expression expression = handler.getSqlSegment(null, DEPT_MAPPED_STATEMENT_ID);

        OrExpression union = assertInstanceOf(OrExpression.class, expression);
        assertTrue(union.getLeftExpression().toString().contains("id = 11"));
        assertTrue(union.getRightExpression()
            .toString()
            .contains("SELECT dept_id FROM sys_role_dept"));
        assertFalse(expression.toString().contains("SELECT id FROM sys_role_dept"));
    }

    @Test
    void shouldUnionMultipleRoleScopesForDeptResource() throws Exception {
        when(provider.getUserData()).thenReturn(new UserData(1L, 11L, Set.of(new RoleData(1L,
            DataScope.DEPT), new RoleData(2L, DataScope.DEPT_AND_CHILD))));
        UserContext context = context(false, false, new RoleContext(1L, "dept", DataScopeEnum.DEPT),
            new RoleContext(2L, "child", DataScopeEnum.DEPT_AND_CHILD));
        when(context.getDeptId()).thenReturn(11L);
        stubLogin(context);
        when(dataResourceService.getByKey("system.dept")).thenReturn(resource(false));
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of());
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            DataSource dataSource = mock(DataSource.class);
            Connection connection = mock(Connection.class);
            DatabaseMetaData metaData = mock(DatabaseMetaData.class);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getDatabaseProductName()).thenReturn("MySQL");
            when(dataSource.getConnection()).thenReturn(connection);
            springUtil.when(() -> SpringUtil.getBean(DataSource.class)).thenReturn(dataSource);

            Expression expression = handler.getSqlSegment(null, DEPT_MAPPED_STATEMENT_ID);

            String sql = expression.toString();
            assertTrue(sql.contains("find_in_set"));
            assertTrue(sql.contains(" OR "));
            assertFalse(sql.contains("SELECT dept_id FROM sys_role_dept"));
        }
    }

    @Test
    void shouldRejectDeptResourceWhenDeptIdMissing() {
        UserContext context = context(false, false, new RoleContext(1L, "role",
            DataScopeEnum.ALL));
        when(context.getDeptId()).thenReturn(null);
        stubLogin(context);
        when(dataResourceService.getByKey("system.dept")).thenReturn(resource(false));

        assertThrows(BusinessException.class,
            () -> handler.getSqlSegment(null, DEPT_MAPPED_STATEMENT_ID));
    }

    private void stubLogin(UserContext context) {
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(context);
    }

    private void stubRules() {
        DataRuleDO rule = new DataRuleDO();
        rule.setId(10L);
        when(dataRuleService.listActiveRules(anyLong(), any())).thenReturn(List.of(rule));
        when(dataRuleService.mapConditions(any())).thenReturn(Map.of());
        when(dataRuleSqlBuilder.build(any(), any(), any(), any())).thenReturn("dept_id = 7");
    }

    private static DataResourceDO resource(boolean adminExempt) {
        DataResourceDO resource = new DataResourceDO();
        resource.setId(1L);
        resource.setAdminExempt(adminExempt);
        return resource;
    }

    private static UserContext context(boolean superAdmin, boolean tenantAdmin,
        RoleContext... roles) {
        UserContext context = mock(UserContext.class);
        when(context.getId()).thenReturn(1L);
        when(context.isSuperAdmin()).thenReturn(superAdmin);
        when(context.isTenantAdmin()).thenReturn(tenantAdmin);
        when(context.getRoles()).thenReturn(Set.of(roles));
        return context;
    }

    private interface TestMapper {

        @DataPermission
        @DataScopeResource(value = "system.user", tableAlias = "t1")
        List<Object> selectList();

        @DataPermission(deptId = "id")
        @DataScopeResource(value = "system.dept")
        List<Object> selectDeptList();
    }
}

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

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import net.sf.jsqlparser.expression.Expression;
import org.junit.jupiter.api.Test;
import top.continew.starter.extension.datapermission.enums.DataScope;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.datapermission.model.RoleData;
import top.continew.starter.extension.datapermission.model.UserData;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.util.Set;
import javax.sql.DataSource;

/**
 * 部门资源数据范围处理器测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DeptDataPermissionHandlerTest {

    private static final Long DEPT_ID = 123L;
    private static final Long ROLE_ID = 9L;

    @Test
    void shouldUseDeptIdAsOrganizationColumnForSelf() throws Exception {
        DeptDataPermissionHandler handler = this.handler(DataScope.SELF, "MySQL");

        Expression expression = handler.getSqlSegment(null, "test");

        assertTrue(expression.toString().contains("id = 123"));
    }

    @Test
    void shouldBuildMysqlSubtreeCondition() throws Exception {
        DeptDataPermissionHandler handler = this.handler(DataScope.DEPT_AND_CHILD, "MySQL");

        Expression expression = handler.getSqlSegment(null, "test");

        String sql = expression.toString();
        assertTrue(sql.contains("find_in_set(123, ancestors)"));
        assertTrue(sql.contains("id IN (SELECT id FROM sys_dept"));
    }

    @Test
    void shouldBuildPostgresqlSubtreeCondition() throws Exception {
        DeptDataPermissionHandler handler = this.handler(DataScope.DEPT_AND_CHILD, "PostgreSQL");

        Expression expression = handler.getSqlSegment(null, "test");

        String sql = expression.toString();
        assertTrue(sql.contains("concat(ancestors, ',') LIKE '%,123,%'"));
        assertTrue(sql.contains("id IN (SELECT id FROM sys_dept"));
    }

    @Test
    void shouldBuildCustomConditionFromRoleDept() {
        DeptDataPermissionHandler handler = this.handler(DataScope.CUSTOM, "MySQL");

        Expression expression = handler.getSqlSegment(null, "test");

        String sql = expression.toString();
        assertTrue(sql.contains("sys_role_dept"));
        assertTrue(sql.contains("role_id = 9"));
        assertTrue(sql.contains("dept_id"));
    }

    @Test
    void shouldBypassAllScope() {
        DeptDataPermissionHandler handler = this.handler(DataScope.ALL, "MySQL");
        Expression where = mock(Expression.class);

        assertSame(where, handler.getSqlSegment(where, "test"));
    }

    @Test
    void shouldFailCloseWithoutUsableRole() {
        DataPermissionUserDataProvider provider = mock(DataPermissionUserDataProvider.class);
        when(provider.isFilter()).thenReturn(true);
        when(provider.getUserData()).thenReturn(new UserData(DEPT_ID, DEPT_ID, Set.of()));
        DeptDataPermissionHandler handler = new DeptDataPermissionHandler(provider,
            this.dataSource("MySQL"));

        assertThrows(DataPermissionException.class, () -> handler.getSqlSegment(null, "test"));
    }

    private DeptDataPermissionHandler handler(DataScope dataScope, String databaseProduct) {
        DataPermissionUserDataProvider provider = mock(DataPermissionUserDataProvider.class);
        when(provider.isFilter()).thenReturn(true);
        when(provider.getUserData()).thenReturn(new UserData(DEPT_ID, DEPT_ID, Set.of(new RoleData(
            ROLE_ID, dataScope))));
        return new DeptDataPermissionHandler(provider, this.dataSource(databaseProduct));
    }

    private DataSource dataSource(String databaseProduct) {
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        DatabaseMetaData metaData = mock(DatabaseMetaData.class);
        try {
            when(dataSource.getConnection()).thenReturn(connection);
            when(connection.getMetaData()).thenReturn(metaData);
            when(metaData.getDatabaseProductName()).thenReturn(databaseProduct);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return dataSource;
    }
}

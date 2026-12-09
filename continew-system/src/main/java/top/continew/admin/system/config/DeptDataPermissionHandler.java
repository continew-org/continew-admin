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

import com.baomidou.mybatisplus.extension.plugins.handler.DataPermissionHandler;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.expression.operators.relational.LikeExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import net.sf.jsqlparser.statement.select.ParenthesedSelect;
import net.sf.jsqlparser.statement.select.PlainSelect;
import net.sf.jsqlparser.statement.select.SelectItem;
import top.continew.starter.data.enums.DatabaseType;
import top.continew.starter.data.util.MetaUtils;
import top.continew.starter.extension.datapermission.enums.DataScope;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.datapermission.model.RoleData;
import top.continew.starter.extension.datapermission.model.UserData;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

import java.util.Collections;
import java.util.Set;
import javax.sql.DataSource;

/**
 * 部门数据资源的数据范围处理器
 *
 * <p>部门资源以部门自身 id 作为组织范围比较列，SELF 与 DEPT 均指向当前主体所属部门。Starter 默认
 * 处理器无法在同一份注解参数下同时表达部门表主键与角色部门关联表列，因此此处按资源语义单独构建。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DeptDataPermissionHandler implements DataPermissionHandler {

    private static final String DEPT_COLUMN = "id";
    private static final String DEPT_TABLE = "sys_dept";
    private static final String ANCESTORS_COLUMN = "ancestors";
    private static final String ROLE_DEPT_TABLE = "sys_role_dept";
    private static final String ROLE_ID_COLUMN = "role_id";
    private static final String ROLE_DEPT_COLUMN = "dept_id";

    private final DataPermissionUserDataProvider userDataProvider;
    private final DataSource dataSource;

    DeptDataPermissionHandler(DataPermissionUserDataProvider userDataProvider,
        DataSource dataSource) {
        this.userDataProvider = userDataProvider;
        this.dataSource = dataSource;
    }

    @Override
    public Expression getSqlSegment(Expression where, String mappedStatementId) {
        if (!userDataProvider.isFilter()) {
            return where;
        }
        UserData userData = userDataProvider.getUserData();
        if (userData == null || !userData.isValid()) {
            throw DataPermissionException.invalidUserData("User data is null or invalid");
        }
        Set<RoleData> roles = userData.getRoles();
        Expression expression = null;
        for (RoleData role : roles) {
            DataScope dataScope = role.getDataScope();
            if (DataScope.ALL.equals(dataScope)) {
                return where;
            }
            Expression scopeExpression = switch (dataScope) {
                case SELF, DEPT -> this.deptEquals(userData.getDeptId());
                case DEPT_AND_CHILD -> this.deptAndChild(userData.getDeptId());
                case CUSTOM -> this.custom(role.getRoleId());
                default -> throw DataPermissionException.unsupportedDataScope(dataScope.toString());
            };
            expression = expression == null
                ? scopeExpression
                : new OrExpression(expression, scopeExpression);
        }
        if (expression == null) {
            throw DataPermissionException.invalidUserData("User data is null or invalid");
        }
        return where == null
            ? expression
            : new AndExpression(where, new ParenthesedExpressionList<>(expression));
    }

    private Expression deptEquals(Long deptId) {
        EqualsTo equalsTo = new EqualsTo();
        equalsTo.setLeftExpression(new Column(DEPT_COLUMN));
        equalsTo.setRightExpression(new LongValue(deptId));
        return equalsTo;
    }

    private Expression deptAndChild(Long deptId) {
        ParenthesedSelect subSelect = new ParenthesedSelect();
        PlainSelect select = new PlainSelect();
        select.setSelectItems(Collections.singletonList(new SelectItem<>(new Column(DEPT_COLUMN))));
        select.setFromItem(new Table(DEPT_TABLE));
        Expression childCondition;
        DatabaseType databaseType = MetaUtils.getDatabaseTypeOrDefault(dataSource,
            DatabaseType.MYSQL);
        if (DatabaseType.POSTGRE_SQL.equals(databaseType)) {
            Function concat = new Function("concat");
            concat.setParameters(new ExpressionList<>(new Column(ANCESTORS_COLUMN),
                new StringValue(",")));
            LikeExpression likeExpression = new LikeExpression();
            likeExpression.setLeftExpression(concat);
            likeExpression.setRightExpression(new StringValue("%," + deptId + ",%"));
            childCondition = likeExpression;
        } else {
            Function findInSet = new Function();
            findInSet.setName("find_in_set");
            findInSet.setParameters(new ExpressionList<>(new LongValue(deptId),
                new Column(ANCESTORS_COLUMN)));
            childCondition = findInSet;
        }
        select.setWhere(new OrExpression(this.deptEquals(deptId), childCondition));
        subSelect.setSelect(select);
        InExpression inExpression = new InExpression();
        inExpression.setLeftExpression(new Column(DEPT_COLUMN));
        inExpression.setRightExpression(subSelect);
        return inExpression;
    }

    private Expression custom(Long roleId) {
        ParenthesedSelect subSelect = new ParenthesedSelect();
        PlainSelect select = new PlainSelect();
        select.setSelectItems(Collections.singletonList(new SelectItem<>(new Column(
            ROLE_DEPT_COLUMN))));
        select.setFromItem(new Table(ROLE_DEPT_TABLE));
        EqualsTo equalsTo = new EqualsTo();
        equalsTo.setLeftExpression(new Column(ROLE_ID_COLUMN));
        equalsTo.setRightExpression(new LongValue(roleId));
        select.setWhere(equalsTo);
        subSelect.setSelect(select);
        InExpression inExpression = new InExpression();
        inExpression.setLeftExpression(new Column(DEPT_COLUMN));
        inExpression.setRightExpression(subSelect);
        return inExpression;
    }
}

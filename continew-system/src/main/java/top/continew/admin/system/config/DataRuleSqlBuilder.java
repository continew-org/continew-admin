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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.DataRuleLogicEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.entity.data.DataRuleConditionDO;
import top.continew.admin.system.model.entity.data.DataRuleDO;
import top.continew.admin.system.service.DataResourceService;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 数据规则 SQL 片段构建器
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class DataRuleSqlBuilder {

    private static final Pattern IDENTIFIER_PATTERN = Pattern.compile("[A-Za-z_]\\w*");
    private static final Pattern NUMBER_PATTERN = Pattern.compile("-?\\d+(\\.\\d+)?");
    private static final Pattern DATE_PATTERN =
        Pattern.compile("\\d{4}-\\d{2}-\\d{2}( \\d{2}:\\d{2}:\\d{2})?");

    private final DataResourceService dataResourceService;

    /**
     * 构建数据规则 SQL 条件
     *
     * @param resourceId   资源 ID
     * @param tableAlias   表别名
     * @param rules        规则列表
     * @param conditionMap 规则条件映射
     * @return SQL 条件，规则为空时返回 null
     */
    public String build(Long resourceId,
        String tableAlias,
        List<DataRuleDO> rules,
        Map<Long, List<DataRuleConditionDO>> conditionMap) {
        if (CollUtil.isEmpty(rules)) {
            return null;
        }
        Map<String, DataResourceFieldDO> fieldMap = dataResourceService.mapFields(resourceId);
        List<String> ruleSqlList = rules.stream()
            .map(rule -> this.buildRule(rule, conditionMap.getOrDefault(rule.getId(), List
                .of()), fieldMap, tableAlias))
            .toList();
        return ruleSqlList.stream().map(sql -> "(" + sql + ")").collect(Collectors.joining(" OR "));
    }

    private String buildRule(DataRuleDO rule,
        List<DataRuleConditionDO> conditions,
        Map<String, DataResourceFieldDO> fieldMap,
        String tableAlias) {
        if (CollUtil.isEmpty(conditions)) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.missingConditions", rule
                    .getId()));
        }
        StringBuilder sql = new StringBuilder();
        for (DataRuleConditionDO condition : conditions) {
            String conditionSql = "(" + this.buildCondition(condition, fieldMap, tableAlias) + ")";
            if (sql.isEmpty()) {
                sql.append(conditionSql);
                continue;
            }
            DataRuleLogicEnum logic = condition.getLogic() == null
                ? DataRuleLogicEnum.AND
                : condition.getLogic();
            sql =
                new StringBuilder("(").append(sql).append(' ').append(logic.getValue()).append(' ')
                    .append(conditionSql)
                    .append(')');
        }
        return sql.toString();
    }

    private String buildCondition(DataRuleConditionDO condition,
        Map<String, DataResourceFieldDO> fieldMap,
        String tableAlias) {
        DataResourceFieldDO field = fieldMap.get(condition.getFieldKey());
        if (field == null) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.fieldKeyMissing", condition
                    .getFieldKey()));
        }
        String column = this.column(field.getColumnName(), tableAlias);
        DataRuleOperatorEnum operator = condition.getOperator();
        if (operator == null) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.operatorMissing"));
        }
        if (operator.isValueIgnored()) {
            return column + " " + operator.getSymbol();
        }
        List<String> values = this.values(condition);
        if (values.isEmpty()) {
            return operator == DataRuleOperatorEnum.NOT_IN ? "1 = 1" : "1 = 0";
        }
        DataValueTypeEnum valueType = this.valueType(condition);
        if (operator == DataRuleOperatorEnum.IN || operator == DataRuleOperatorEnum.NOT_IN) {
            String joined = values.stream()
                .map(value -> this.literal(value, valueType))
                .collect(Collectors.joining(", "));
            return column + " " + operator.getSymbol() + " (" + joined + ")";
        }
        return column + " " + operator.getSymbol() + " " + this.literal(values.get(0), valueType);
    }

    private List<String> values(DataRuleConditionDO condition) {
        DataValueSourceEnum source = condition.getValueSource() == null
            ? DataValueSourceEnum.FIXED
            : condition.getValueSource();
        UserContext userContext = UserContextHolder.getContext();
        return switch (source) {
            case CURRENT_USER -> userContext.getId() == null
                ? List.of()
                : List.of(userContext.getId().toString());
            case CURRENT_DEPT -> userContext.getDeptId() == null
                ? List.of()
                : List.of(userContext.getDeptId().toString());
            case CURRENT_ROLE -> this.roleIds(userContext);
            case FIXED -> this.fixedValues(condition);
        };
    }

    private List<String> roleIds(UserContext userContext) {
        Set<RoleContext> roles = userContext.getRoles();
        if (CollUtil.isEmpty(roles)) {
            return List.of();
        }
        return roles.stream().map(role -> role.getId().toString()).toList();
    }

    private List<String> fixedValues(DataRuleConditionDO condition) {
        String value = condition.getValue();
        if (StrUtil.isEmpty(value)) {
            return List.of();
        }
        DataRuleOperatorEnum operator = condition.getOperator();
        if (operator != DataRuleOperatorEnum.IN && operator != DataRuleOperatorEnum.NOT_IN) {
            return List.of(value);
        }
        return StrUtil.split(value, ',', true, true);
    }

    private DataValueTypeEnum valueType(DataRuleConditionDO condition) {
        DataValueSourceEnum source = condition.getValueSource();
        if (source != null && source != DataValueSourceEnum.FIXED) {
            return DataValueTypeEnum.NUMBER;
        }
        return condition.getValueType() == null ? DataValueTypeEnum.STRING
            : condition.getValueType();
    }

    private String literal(String value, DataValueTypeEnum valueType) {
        if (StrUtil.isEmpty(value)) {
            return "''";
        }
        return switch (valueType) {
            case NUMBER -> this.numberLiteral(value);
            case DATE -> this.dateLiteral(value);
            case STRING -> this.stringLiteral(value);
        };
    }

    private String numberLiteral(String value) {
        if (!NUMBER_PATTERN.matcher(value).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidNumber", value));
        }
        return new BigDecimal(value).toPlainString();
    }

    private String dateLiteral(String value) {
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidDate", value));
        }
        return "'" + value + "'";
    }

    private String stringLiteral(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'";
    }

    private String column(String columnName, String tableAlias) {
        if (StrUtil.isEmpty(columnName) || !IDENTIFIER_PATTERN.matcher(columnName).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidColumn", columnName));
        }
        if (StrUtil.isEmpty(tableAlias)) {
            return columnName;
        }
        if (!IDENTIFIER_PATTERN.matcher(tableAlias).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidTableAlias",
                    tableAlias));
        }
        return tableAlias + "." + columnName;
    }
}

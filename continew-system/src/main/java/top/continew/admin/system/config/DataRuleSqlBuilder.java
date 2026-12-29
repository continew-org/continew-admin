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
import top.continew.starter.encrypt.field.util.EncryptHelper;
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

    /**
     * 根据数据规则与条件列表构建 SQL 过滤片段。
     *
     * @param rule 数据规则实体
     * @param conditions 数据规则条件列表
     * @param fieldMap 按字段标识映射的字段定义
     * @param tableAlias 数据表别名
     * @return SQL 条件片段
     */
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

    /**
     * 将单个数据规则条件转换为 SQL 条件片段。
     *
     * @param condition 数据规则条件
     * @param fieldMap 按字段标识映射的字段定义
     * @param tableAlias 数据表别名
     * @return SQL 条件片段
     */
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
        if (!field.supports(operator)) {
            throw new DataPermissionException(AdminMessages.text(
                "system.dataRule.operatorUnsupported", field.getFieldName(), operator
                    .getDescription()));
        }
        DataValueSourceEnum source = condition.getValueSource() == null
            ? DataValueSourceEnum.FIXED
            : condition.getValueSource();
        DataValueTypeEnum valueType = this.valueType(source, field);
        boolean encrypted = Boolean.TRUE.equals(field.getEncrypted());
        this.validateOperator(field, operator, source, valueType, encrypted);
        if (operator.isValueIgnored()) {
            return column + " " + operator.getSymbol();
        }
        List<String> values = this.values(condition, source);
        if (values.isEmpty()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.valueRequired"));
        }
        if (encrypted) {
            values = values.stream().map(EncryptHelper::encrypt).toList();
        }
        if (operator == DataRuleOperatorEnum.IN || operator == DataRuleOperatorEnum.NOT_IN) {
            String joined = values.stream()
                .map(value -> this.literal(value, valueType))
                .collect(Collectors.joining(", "));
            return column + " " + operator.getSymbol() + " (" + joined + ")";
        }
        return column + " " + operator.getSymbol() + " " + this.literal(values.get(0), valueType);
    }

    /**
     * 校验运算符与字段值类型、密文状态及值来源的兼容性
     *
     * @param field     字段定义
     * @param operator  运算符
     * @param source    值来源
     * @param valueType 条件值类型
     * @param encrypted 字段是否加密
     * @throws DataPermissionException 运算符或值来源不兼容时抛出
     */
    private void validateOperator(DataResourceFieldDO field,
        DataRuleOperatorEnum operator,
        DataValueSourceEnum source,
        DataValueTypeEnum valueType,
        boolean encrypted) {
        if (valueType == null) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.valueTypeMissing", field.getFieldName()));
        }
        if (!operator.supports(valueType)) {
            throw new DataPermissionException(AdminMessages.text(
                "system.dataRule.operatorIncompatible", field.getFieldName(), valueType
                    .getDescription(),
                operator.getDescription()));
        }
        if (encrypted && !operator.supportsEncrypted()) {
            throw new DataPermissionException(AdminMessages.text(
                "system.dataRule.encryptedOperatorUnsupported", field.getFieldName(), operator
                    .getDescription()));
        }
        if (encrypted && source != DataValueSourceEnum.FIXED) {
            throw new DataPermissionException(AdminMessages.text(
                "system.dataRule.encryptedValueSourceUnsupported", field.getFieldName()));
        }
        if (!encrypted && source != DataValueSourceEnum.FIXED
            && field.getValueType() != DataValueTypeEnum.NUMBER) {
            throw new DataPermissionException(AdminMessages.text(
                "system.dataRule.valueSourceUnsupported", field.getFieldName(), field
                    .getValueType()
                    .getDescription(),
                source.getDescription()));
        }
    }

    /**
     * 按值来源解析条件值，固定来源取配置值，其余来源取当前用户上下文
     *
     * @param condition 规则条件
     * @param source    值来源
     * @return 条件值列表
     */
    private List<String> values(DataRuleConditionDO condition, DataValueSourceEnum source) {
        if (source == DataValueSourceEnum.FIXED) {
            return this.fixedValues(condition);
        }
        UserContext userContext = UserContextHolder.getContext();
        return switch (source) {
            case CURRENT_USER -> userContext.getId() == null
                ? List.of()
                : List.of(userContext.getId().toString());
            case CURRENT_DEPT -> userContext.getDeptId() == null
                ? List.of()
                : List.of(userContext.getDeptId().toString());
            case CURRENT_ROLE -> this.roleIds(userContext);
            case FIXED -> List.of();
        };
    }

    /**
     * 提取用户上下文中的角色 ID 字符串列表。
     *
     * @param userContext 用户上下文
     * @return 角色 ID 字符串列表
     */
    private List<String> roleIds(UserContext userContext) {
        Set<RoleContext> roles = userContext.getRoles();
        if (CollUtil.isEmpty(roles)) {
            return List.of();
        }
        return roles.stream().map(role -> role.getId().toString()).toList();
    }

    /**
     * 解析条件中的固定比较值，IN 条件按逗号拆分。
     *
     * @param condition 数据规则条件
     * @return 固定值列表
     */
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

    /**
     * 解析条件值类型，固定来源取字段声明类型，其余来源按数值处理
     *
     * @param source 值来源
     * @param field  字段定义
     * @return 条件值类型
     * @throws DataPermissionException 字段未声明值类型时抛出
     */
    private DataValueTypeEnum valueType(DataValueSourceEnum source,
        DataResourceFieldDO field) {
        if (field.getValueType() == null) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.valueTypeMissing", field.getFieldName()));
        }
        return source == DataValueSourceEnum.FIXED ? field.getValueType()
            : DataValueTypeEnum.NUMBER;
    }

    /**
     * 按值类型生成安全的 SQL 字面量。
     *
     * @param value 原始值
     * @param valueType 值类型
     * @return SQL 字面量
     */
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

    /**
     * 校验并规范化数字字面量。
     *
     * @param value 原始值
     * @return 数字 SQL 字面量
     */
    private String numberLiteral(String value) {
        if (!NUMBER_PATTERN.matcher(value).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidNumber", value));
        }
        return new BigDecimal(value).toPlainString();
    }

    /**
     * 校验日期格式并生成日期 SQL 字面量。
     *
     * @param value 原始值
     * @return 日期 SQL 字面量
     */
    private String dateLiteral(String value) {
        if (!DATE_PATTERN.matcher(value).matches()) {
            throw new DataPermissionException(
                AdminMessages.text("system.dataRule.invalidDate", value));
        }
        return "'" + value + "'";
    }

    /**
     * 转义字符串并生成字符串 SQL 字面量。
     *
     * @param value 原始值
     * @return 字符串 SQL 字面量
     */
    private String stringLiteral(String value) {
        return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'";
    }

    /**
     * 校验列名与表别名并拼接带别名的列引用。
     *
     * @param columnName 数据列名
     * @param tableAlias 数据表别名
     * @return 带别名的列引用
     */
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

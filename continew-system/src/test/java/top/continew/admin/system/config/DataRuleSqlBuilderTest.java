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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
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

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 数据规则 SQL 片段构建器测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataRuleSqlBuilderTest {

    private static final Long RESOURCE_ID = 1L;

    private DataResourceService dataResourceService;
    private DataRuleSqlBuilder builder;
    private MockedStatic<UserContextHolder> userContextHolder;

    @BeforeEach
    void setUp() {
        dataResourceService = mock(DataResourceService.class);
        builder = new DataRuleSqlBuilder(dataResourceService);
        userContextHolder = mockStatic(UserContextHolder.class);
    }

    @AfterEach
    void tearDown() {
        userContextHolder.close();
    }

    @Test
    void shouldReturnNullWhenRulesEmpty() {
        assertNull(builder.build(RESOURCE_ID, "t1", List.of(), Map.of()));
    }

    @Test
    void shouldBuildOrRulesWithFixedAndCurrentUserValues() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("deptId", field("deptId",
            "dept_id", DataValueTypeEnum.NUMBER), "username",
            field("username", "username",
                DataValueTypeEnum.STRING),
            "createUser", field("createUser", "create_user",
                DataValueTypeEnum.NUMBER)));
        UserContext userContext = new UserContext();
        userContext.setId(5L);
        userContext.setDeptId(7L);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(userContext);

        DataRuleDO first = new DataRuleDO();
        first.setId(1L);
        DataRuleDO second = new DataRuleDO();
        second.setId(2L);
        List<DataRuleConditionDO> firstConditions = List.of(condition("deptId",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_DEPT, null, null, null),
            condition(
                "username", DataRuleOperatorEnum.LIKE, DataValueSourceEnum.FIXED, "o'brien",
                DataValueTypeEnum.STRING, DataRuleLogicEnum.AND));
        List<DataRuleConditionDO> secondConditions = List.of(condition("createUser",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_USER, null, null, null));

        String sql = builder.build(RESOURCE_ID, "t1", List.of(first, second), Map.of(1L,
            firstConditions, 2L, secondConditions));

        assertEquals(
            "(((t1.dept_id = 7) AND (t1.username LIKE 'o''brien'))) OR ((t1.create_user = 5))",
            sql);
    }

    @Test
    void shouldCombineConditionsLeftToRightWithExplicitGrouping() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("username", field(
            "username", "username", DataValueTypeEnum.STRING), "deptId",
            field("deptId", "dept_id", DataValueTypeEnum.NUMBER), "createUser", field(
                "createUser", "create_user", DataValueTypeEnum.NUMBER)));
        UserContext userContext = new UserContext();
        userContext.setId(5L);
        userContext.setDeptId(7L);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(userContext);
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("username",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.FIXED, "a", DataValueTypeEnum.STRING,
            null),
            condition(
                "deptId", DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_DEPT, null, null,
                DataRuleLogicEnum.OR),
            condition(
                "createUser", DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_USER, null,
                null, DataRuleLogicEnum.AND));

        String sql = builder.build(RESOURCE_ID, "t1", List.of(rule), Map.of(1L, conditions));

        assertEquals(
            "((((t1.username = 'a') OR (t1.dept_id = 7)) AND (t1.create_user = 5)))", sql);
    }

    @Test
    void shouldThrowWhenRuleHasNoConditions() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of());
        DataRuleDO rule = new DataRuleDO();
        rule.setId(9L);
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of();

        assertThrows(DataPermissionException.class, () -> builder.build(RESOURCE_ID, "t1", rules,
            conditionMap));
    }

    @Test
    void shouldRejectEmptyFixedInAndNotInValues() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("username", field(
            "username", "username", DataValueTypeEnum.STRING)));

        assertThrows(DataPermissionException.class, () -> buildSingle("username",
            DataRuleOperatorEnum.IN, DataValueSourceEnum.FIXED, ""));
        assertThrows(DataPermissionException.class, () -> buildSingle("username",
            DataRuleOperatorEnum.NOT_IN, DataValueSourceEnum.FIXED, ","));
        assertThrows(DataPermissionException.class, () -> buildSingle("username",
            DataRuleOperatorEnum.NOT_IN, DataValueSourceEnum.FIXED, " "));
    }

    @Test
    void emptyOperatorsMeansUnrestricted() {
        DataResourceFieldDO field = field("username", "username", DataValueTypeEnum.STRING);
        field.setOperators(null);
        assertTrue(field.supports(DataRuleOperatorEnum.EQ));
        field.setOperators(" ");
        assertTrue(field.supports(DataRuleOperatorEnum.LIKE));
        field.setOperators("NE");
        assertFalse(field.supports(DataRuleOperatorEnum.EQ));
        assertTrue(field.supports(DataRuleOperatorEnum.NE));
    }

    @Test
    void shouldRejectEmptyCurrentDeptForNotIn() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("deptId", field("deptId",
            "dept_id", DataValueTypeEnum.NUMBER)));
        UserContext userContext = new UserContext();
        userContext.setId(5L);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(userContext);

        assertThrows(DataPermissionException.class, () -> buildSingle("deptId",
            DataRuleOperatorEnum.NOT_IN, DataValueSourceEnum.CURRENT_DEPT, null));
    }

    @Test
    void shouldRejectEmptyEncryptedNotInValues() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("phone",
            encryptedField("phone", "phone", "EQ,NE,IN,NOT_IN")));

        assertThrows(DataPermissionException.class, () -> buildSingle("phone",
            DataRuleOperatorEnum.NOT_IN, DataValueSourceEnum.FIXED, ","));
    }

    @Test
    void shouldThrowWhenFieldNotRegistered() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of());
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);

        List<DataRuleConditionDO> conditions = List.of(condition("unknown", DataRuleOperatorEnum.EQ,
            DataValueSourceEnum.CURRENT_USER, null, null, null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class, () -> builder.build(RESOURCE_ID, "t1", rules,
            conditionMap));
    }

    @Test
    void shouldThrowWhenTableAliasNotIdentifier() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("deptId", field("deptId",
            "dept_id", DataValueTypeEnum.NUMBER)));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("deptId",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_DEPT, null, null, null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class,
            () -> builder.build(RESOURCE_ID, "t1;drop", rules,
                conditionMap));
    }

    @Test
    void shouldEncryptFixedValueForEncryptedField() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("phone",
            encryptedField("phone", "phone", "EQ,NE,IN,NOT_IN")));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("phone",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.FIXED, "13800000000",
            DataValueTypeEnum.STRING, null));
        try (var encryptHelper = mockStatic(EncryptHelper.class)) {
            encryptHelper.when(() -> EncryptHelper.encrypt("13800000000"))
                .thenReturn("cipher");
            String sql = builder.build(RESOURCE_ID, "t1", List.of(rule), Map.of(1L, conditions));

            assertEquals("((t1.phone = 'cipher'))", sql);
        }
    }

    @Test
    void shouldThrowWhenEncryptedFieldUsesLike() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("phone",
            encryptedField("phone", "phone", "EQ,NE,LIKE,IN")));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("phone",
            DataRuleOperatorEnum.LIKE, DataValueSourceEnum.FIXED, "138", DataValueTypeEnum.STRING,
            null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class,
            () -> builder.build(RESOURCE_ID, "t1", rules, conditionMap));
    }

    @Test
    void shouldThrowWhenOperatorNotDeclaredForField() {
        DataResourceFieldDO field = field("status", "status", DataValueTypeEnum.NUMBER);
        field.setOperators("EQ,NE");
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("status", field));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("status",
            DataRuleOperatorEnum.GT, DataValueSourceEnum.FIXED, "1", DataValueTypeEnum.NUMBER,
            null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class,
            () -> builder.build(RESOURCE_ID, "t1", rules, conditionMap));
    }

    @Test
    void shouldThrowWhenOperatorIncompatibleWithValueType() {
        DataResourceFieldDO field = field("status", "status", DataValueTypeEnum.NUMBER);
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("status", field));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("status",
            DataRuleOperatorEnum.LIKE, DataValueSourceEnum.FIXED, "1", DataValueTypeEnum.NUMBER,
            null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class,
            () -> builder.build(RESOURCE_ID, "t1", rules, conditionMap));
    }

    @Test
    void shouldThrowWhenDynamicSourceUsedOnStringField() {
        DataResourceFieldDO field = field("username", "username", DataValueTypeEnum.STRING);
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("username", field));
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("username",
            DataRuleOperatorEnum.EQ, DataValueSourceEnum.CURRENT_USER, null,
            DataValueTypeEnum.STRING, null));
        List<DataRuleDO> rules = List.of(rule);
        Map<Long, List<DataRuleConditionDO>> conditionMap = Map.of(1L, conditions);

        assertThrows(DataPermissionException.class,
            () -> builder.build(RESOURCE_ID, "t1", rules, conditionMap));
    }

    @Test
    void shouldRenderCurrentRoleValues() {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of("createUser", field(
            "createUser", "create_user", DataValueTypeEnum.NUMBER)));
        UserContext userContext = new UserContext();
        Set<RoleContext> roles = new LinkedHashSet<>();
        roles.add(new RoleContext(3L, "role", null));
        roles.add(new RoleContext(4L, "role2", null));
        userContext.setRoles(roles);
        userContextHolder.when(UserContextHolder::getContext).thenReturn(userContext);
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition("createUser",
            DataRuleOperatorEnum.IN, DataValueSourceEnum.CURRENT_ROLE, null, null, null));

        String sql = builder.build(RESOURCE_ID, null, List.of(rule), Map.of(1L, conditions));

        assertEquals("((create_user IN (3, 4)))", sql);
    }

    private String buildSingle(String fieldKey,
        DataRuleOperatorEnum operator,
        DataValueSourceEnum valueSource,
        String value) {
        DataRuleDO rule = new DataRuleDO();
        rule.setId(1L);
        List<DataRuleConditionDO> conditions = List.of(condition(fieldKey, operator, valueSource,
            value, null, null));
        return builder.build(RESOURCE_ID, "t1", List.of(rule), Map.of(1L, conditions));
    }

    private static DataResourceFieldDO field(String fieldKey, String columnName,
        DataValueTypeEnum valueType) {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey(fieldKey);
        field.setFieldName(fieldKey);
        field.setColumnName(columnName);
        field.setValueType(valueType);
        field.setOperators("EQ,NE,LIKE,NOT_LIKE,GT,GE,LT,LE,IN,NOT_IN,IS_NULL,IS_NOT_NULL");
        return field;
    }

    private static DataResourceFieldDO encryptedField(String fieldKey,
        String columnName,
        String operators) {
        DataResourceFieldDO field = field(fieldKey, columnName, DataValueTypeEnum.STRING);
        field.setEncrypted(true);
        field.setOperators(operators);
        return field;
    }

    private static DataRuleConditionDO condition(String fieldKey,
        DataRuleOperatorEnum operator,
        DataValueSourceEnum valueSource,
        String value,
        DataValueTypeEnum valueType,
        DataRuleLogicEnum logic) {
        DataRuleConditionDO condition = new DataRuleConditionDO();
        condition.setFieldKey(fieldKey);
        condition.setOperator(operator);
        condition.setValueSource(valueSource);
        condition.setValue(value);
        condition.setValueType(valueType);
        condition.setLogic(logic);
        return condition;
    }
}

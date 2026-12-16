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

package top.continew.admin.system.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.handler.StarterValidatorOverwrite;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.mapper.data.DataRuleConditionMapper;
import top.continew.admin.system.mapper.data.DataRuleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.req.data.DataRuleConditionReq;
import top.continew.admin.system.model.req.data.DataRuleReq;
import top.continew.admin.system.model.req.data.RoleDataFieldReq;
import top.continew.admin.system.model.resp.data.DataResourceFieldResp;
import top.continew.admin.system.model.resp.data.DataResourceResp;
import top.continew.admin.system.model.resp.data.RoleDataFieldResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.core.exception.BusinessException;

import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 数据规则条件校验测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataRuleServiceImplValidationTest {

    private static final Long RESOURCE_ID = 1L;
    private static final String FIELD_KEY = "createUser";

    private DataRuleServiceImpl dataRuleService;
    private DataResourceService dataResourceService;
    private RoleDataFieldMapper roleDataFieldMapper;
    private Validator previousValidator;

    @BeforeEach
    void setUp() {
        Validator jakartaValidator = mock(Validator.class);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(jakartaValidator);
            previousValidator = StarterValidatorOverwrite.overwriteInstance(jakartaValidator);
        }
        dataResourceService = mock(DataResourceService.class);
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey(FIELD_KEY);
        field.setFieldName("创建人");
        field.setValueType(DataValueTypeEnum.NUMBER);
        field.setOperators("EQ,NE,IS_NULL");
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of(FIELD_KEY, field));
        roleDataFieldMapper = mock(RoleDataFieldMapper.class);
        dataRuleService = new DataRuleServiceImpl(mock(DataRuleMapper.class),
            mock(DataRuleConditionMapper.class),
            mock(RoleDataRuleMapper.class),
            roleDataFieldMapper,
            dataResourceService,
            mock(RoleService.class),
            mock(RoleDeptService.class));
    }

    @AfterEach
    void tearDown() {
        if (previousValidator != null) {
            StarterValidatorOverwrite.overwriteInstance(previousValidator);
            previousValidator = null;
        }
    }

    @Test
    void shouldAllowDynamicValueSourceWithoutValue() {
        DataRuleReq req = request(DataValueSourceEnum.CURRENT_USER, DataRuleOperatorEnum.EQ);

        assertThatCode(() -> validate(req)).doesNotThrowAnyException();
    }

    @Test
    void shouldRequireValueForFixedValueSource() {
        DataRuleReq req = request(DataValueSourceEnum.FIXED, DataRuleOperatorEnum.EQ);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("条件值不能为空");
    }

    @Test
    void shouldAllowValueIgnoredOperatorWithoutValue() {
        DataRuleReq req = request(DataValueSourceEnum.FIXED, DataRuleOperatorEnum.IS_NULL);

        assertThatCode(() -> validate(req)).doesNotThrowAnyException();
    }

    @Test
    void shouldRejectLikeOnEncryptedField() {
        useField(encryptedPhone("EQ,NE,LIKE,IN"));
        DataRuleReq req = request("phone", DataValueTypeEnum.STRING, "13800000000",
            DataValueSourceEnum.FIXED, DataRuleOperatorEnum.LIKE);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("加密字段");
    }

    @Test
    void shouldRejectDynamicSourceOnEncryptedField() {
        useField(encryptedPhone("EQ,NE,IN,NOT_IN"));
        DataRuleReq req = request("phone", DataValueTypeEnum.STRING, null,
            DataValueSourceEnum.CURRENT_USER, DataRuleOperatorEnum.EQ);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("仅支持固定值来源");
    }

    @Test
    void shouldAllowEqualsOnEncryptedField() {
        useField(encryptedPhone("EQ,NE,IN,NOT_IN"));
        DataRuleReq req = request("phone", DataValueTypeEnum.STRING, "13800000000",
            DataValueSourceEnum.FIXED, DataRuleOperatorEnum.EQ);

        assertThatCode(() -> validate(req)).doesNotThrowAnyException();
    }

    @Test
    void shouldRejectValueTypeMismatch() {
        DataRuleReq req = request(DataValueTypeEnum.STRING, DataValueSourceEnum.FIXED,
            DataRuleOperatorEnum.EQ);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("值类型应为");
    }

    @Test
    void shouldRejectOperatorIncompatibleWithFieldType() {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey("username");
        field.setFieldName("用户名");
        field.setValueType(DataValueTypeEnum.NUMBER);
        field.setOperators("EQ,LIKE");
        useField(field);
        DataRuleReq req = request("username", DataValueTypeEnum.NUMBER, "1",
            DataValueSourceEnum.FIXED, DataRuleOperatorEnum.LIKE);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("不支持运算符");
    }

    @Test
    void shouldRejectEmptyInAndNotInValueLists() {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey("username");
        field.setFieldName("用户名");
        field.setValueType(DataValueTypeEnum.STRING);
        field.setOperators("IN,NOT_IN");
        useField(field);

        DataRuleReq commaOnly = request("username", DataValueTypeEnum.STRING, ",",
            DataValueSourceEnum.FIXED, DataRuleOperatorEnum.NOT_IN);
        DataRuleReq blankOnly = request("username", DataValueTypeEnum.STRING, " ",
            DataValueSourceEnum.FIXED, DataRuleOperatorEnum.IN);

        assertThatThrownBy(() -> validate(commaOnly)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("至少一个非空项");
        assertThatThrownBy(() -> validate(blankOnly)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("至少一个非空项");
    }

    @Test
    void shouldRejectDynamicSourceOnNonNumericField() {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey("username");
        field.setFieldName("用户名");
        field.setValueType(DataValueTypeEnum.STRING);
        field.setOperators("EQ");
        useField(field);
        DataRuleReq req = request("username", DataValueTypeEnum.STRING, null,
            DataValueSourceEnum.CURRENT_USER, DataRuleOperatorEnum.EQ);

        assertThatThrownBy(() -> validate(req)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("不支持值来源");
    }

    @SuppressWarnings("unchecked")
    @Test
    void shouldNormalizeNonWritableFieldAccessInRolePermission() {
        DataResourceResp resource = new DataResourceResp();
        resource.setId(RESOURCE_ID);
        resource.setFields(List.of(resourceField(31L, "createUser", false),
            resourceField(32L, "username", true), resourceField(33L, "createTime", false)));
        when(dataResourceService.list()).thenReturn(List.of(resource));
        LambdaQueryChainWrapper<RoleDataFieldDO> chain = mock(LambdaQueryChainWrapper.class);
        when(chain.eq(any(SFunction.class), any())).thenReturn(chain);
        when(chain.list()).thenReturn(List.of(roleField(31L, DataFieldAccessEnum.READ_WRITE),
            roleField(33L, DataFieldAccessEnum.MASK)));
        when(roleDataFieldMapper.lambdaQuery()).thenReturn(chain);

        List<RoleDataFieldResp> result = ReflectionTestUtils.invokeMethod(dataRuleService,
            "listRoleFieldsResp", 7L);
        Map<String, RoleDataFieldResp> byKey = result.stream()
            .collect(Collectors.toMap(RoleDataFieldResp::getFieldKey, Function.identity()));

        assertThat(byKey.get("createUser").getWritable()).isFalse();
        assertThat(byKey.get("createUser").getAccess()).isEqualTo(DataFieldAccessEnum.READ_ONLY);
        assertThat(byKey.get("username").getWritable()).isTrue();
        assertThat(byKey.get("username").getAccess()).isEqualTo(DataFieldAccessEnum.READ_WRITE);
        assertThat(byKey.get("createTime").getAccess()).isEqualTo(DataFieldAccessEnum.MASK);
    }

    @SuppressWarnings("unchecked")
    @Test
    void shouldSaveAllowedFieldAccessForWritableAndNonWritableFields() {
        DataResourceFieldDO readOnlyField = new DataResourceFieldDO();
        readOnlyField.setId(31L);
        readOnlyField.setFieldName("创建人");
        readOnlyField.setWritable(false);
        DataResourceFieldDO writableField = new DataResourceFieldDO();
        writableField.setId(32L);
        writableField.setFieldName("用户名");
        writableField.setWritable(true);
        when(dataResourceService.listFieldsByIds(any()))
            .thenReturn(List.of(readOnlyField, writableField));
        LambdaUpdateChainWrapper<RoleDataFieldDO> updateChain =
            mock(LambdaUpdateChainWrapper.class);
        when(updateChain.eq(any(SFunction.class), any())).thenReturn(updateChain);
        when(updateChain.remove()).thenReturn(true);
        when(roleDataFieldMapper.lambdaUpdate()).thenReturn(updateChain);
        RoleDataFieldReq readOnlyReq = new RoleDataFieldReq();
        readOnlyReq.setResourceFieldId(31L);
        readOnlyReq.setAccess(DataFieldAccessEnum.READ_ONLY);
        RoleDataFieldReq readWriteReq = new RoleDataFieldReq();
        readWriteReq.setResourceFieldId(32L);
        readWriteReq.setAccess(DataFieldAccessEnum.READ_WRITE);

        List<RoleDataFieldReq> fields = List.of(readOnlyReq, readWriteReq);
        assertThatCode(() -> ReflectionTestUtils.invokeMethod(dataRuleService,
            "saveRoleFields", 7L, fields)).doesNotThrowAnyException();

        verify(updateChain).remove();
        ArgumentCaptor<RoleDataFieldDO> captor = ArgumentCaptor.forClass(RoleDataFieldDO.class);
        verify(roleDataFieldMapper, times(2)).insert(captor.capture());
        assertThat(captor.getAllValues())
            .extracting(RoleDataFieldDO::getResourceFieldId, RoleDataFieldDO::getAccess)
            .containsExactly(Tuple.tuple(31L,
                DataFieldAccessEnum.READ_ONLY),
                Tuple.tuple(32L,
                    DataFieldAccessEnum.READ_WRITE));
    }

    @Test
    void shouldRejectReadWriteConfigurationForNonWritableField() {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setId(31L);
        field.setFieldName("创建人");
        field.setWritable(false);
        when(dataResourceService.listFieldsByIds(any())).thenReturn(List.of(field));
        RoleDataFieldReq req = new RoleDataFieldReq();
        req.setResourceFieldId(31L);
        req.setAccess(DataFieldAccessEnum.READ_WRITE);

        List<RoleDataFieldReq> fields = List.of(req);
        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(dataRuleService,
            "saveRoleFields", 7L, fields)).isInstanceOf(BusinessException.class)
            .hasMessageContaining("不可配置为读写");
        verifyNoInteractions(roleDataFieldMapper);
    }

    private static DataResourceFieldResp resourceField(Long id, String fieldKey,
        boolean writable) {
        DataResourceFieldResp field = new DataResourceFieldResp();
        field.setId(id);
        field.setFieldKey(fieldKey);
        field.setFieldName(fieldKey);
        field.setWritable(writable);
        return field;
    }

    private static RoleDataFieldDO roleField(Long fieldId, DataFieldAccessEnum access) {
        RoleDataFieldDO field = new RoleDataFieldDO();
        field.setRoleId(7L);
        field.setResourceFieldId(fieldId);
        field.setAccess(access);
        return field;
    }

    private void useField(DataResourceFieldDO field) {
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of(field.getFieldKey(),
            field));
    }

    private static DataResourceFieldDO encryptedPhone(String operators) {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey("phone");
        field.setFieldName("手机号码");
        field.setValueType(DataValueTypeEnum.STRING);
        field.setOperators(operators);
        field.setEncrypted(true);
        return field;
    }

    private void validate(DataRuleReq req) {
        ReflectionTestUtils.invokeMethod(dataRuleService, "validateConditions", req, RESOURCE_ID);
    }

    private DataRuleReq request(DataValueSourceEnum valueSource, DataRuleOperatorEnum operator) {
        return request(DataValueTypeEnum.NUMBER, valueSource, operator);
    }

    private DataRuleReq request(DataValueTypeEnum valueType,
        DataValueSourceEnum valueSource,
        DataRuleOperatorEnum operator) {
        return request(FIELD_KEY, valueType, null, valueSource, operator);
    }

    private DataRuleReq request(String fieldKey,
        DataValueTypeEnum valueType,
        String value,
        DataValueSourceEnum valueSource,
        DataRuleOperatorEnum operator) {
        DataRuleConditionReq condition = new DataRuleConditionReq();
        condition.setFieldKey(fieldKey);
        condition.setOperator(operator);
        condition.setValueType(valueType);
        condition.setValueSource(valueSource);
        condition.setValue(value);
        DataRuleReq req = new DataRuleReq();
        req.setConditions(List.of(condition));
        return req;
    }
}

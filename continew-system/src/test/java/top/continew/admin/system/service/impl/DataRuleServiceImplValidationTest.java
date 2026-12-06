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

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.handler.StarterValidatorOverwrite;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.mapper.data.DataRuleConditionMapper;
import top.continew.admin.system.mapper.data.DataRuleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.req.data.DataRuleConditionReq;
import top.continew.admin.system.model.req.data.DataRuleReq;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.core.exception.BusinessException;

import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;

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
    private Validator previousValidator;

    @BeforeEach
    void setUp() {
        Validator jakartaValidator = mock(Validator.class);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(jakartaValidator);
            previousValidator = StarterValidatorOverwrite.overwriteInstance(jakartaValidator);
        }
        DataResourceService dataResourceService = mock(DataResourceService.class);
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey(FIELD_KEY);
        field.setFieldName("创建人");
        field.setOperators("EQ,NE,IS_NULL");
        when(dataResourceService.mapFields(RESOURCE_ID)).thenReturn(Map.of(FIELD_KEY, field));
        dataRuleService = new DataRuleServiceImpl(mock(DataRuleMapper.class),
            mock(DataRuleConditionMapper.class),
            mock(RoleDataRuleMapper.class),
            mock(RoleDataFieldMapper.class),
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

    private void validate(DataRuleReq req) {
        ReflectionTestUtils.invokeMethod(dataRuleService, "validateConditions", req, RESOURCE_ID);
    }

    private DataRuleReq request(DataValueSourceEnum valueSource, DataRuleOperatorEnum operator) {
        DataRuleConditionReq condition = new DataRuleConditionReq();
        condition.setFieldKey(FIELD_KEY);
        condition.setOperator(operator);
        condition.setValueType(DataValueTypeEnum.NUMBER);
        condition.setValueSource(valueSource);
        DataRuleReq req = new DataRuleReq();
        req.setConditions(List.of(condition));
        return req;
    }
}

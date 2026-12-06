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

package top.continew.admin.system.model.req.data;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.admin.system.enums.DataRuleLogicEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;

/**
 * 数据规则条件修改参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "数据规则条件修改参数")
public class DataRuleConditionReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "字段标识")
    @NotBlank(message = "{validation.dataRule.field.required}")
    private String fieldKey;

    @Schema(description = "运算符")
    @NotNull(message = "{validation.dataRule.operator.required}")
    private DataRuleOperatorEnum operator;

    @Schema(description = "值类型")
    @NotNull(message = "{validation.dataRule.valueType.required}")
    private DataValueTypeEnum valueType;

    @Schema(description = "值来源")
    @NotNull(message = "{validation.dataRule.valueSource.required}")
    private DataValueSourceEnum valueSource;

    @Schema(description = "条件值")
    @Size(max = 255, message = "{validation.dataRule.value.maxLength}")
    private String value;

    @Schema(description = "与上一个条件的逻辑关系")
    private DataRuleLogicEnum logic;
}

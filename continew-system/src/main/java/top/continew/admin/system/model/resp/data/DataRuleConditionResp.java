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

package top.continew.admin.system.model.resp.data;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.admin.system.enums.DataRuleLogicEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;

import java.io.Serial;
import java.io.Serializable;

/**
 * 数据规则条件响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "数据规则条件响应参数")
public class DataRuleConditionResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "ID")
    private Long id;

    @Schema(description = "字段标识")
    private String fieldKey;

    @Schema(description = "字段名称")
    private String fieldName;

    @Schema(description = "运算符")
    private DataRuleOperatorEnum operator;

    @Schema(description = "值类型")
    private DataValueTypeEnum valueType;

    @Schema(description = "值来源")
    private DataValueSourceEnum valueSource;

    @Schema(description = "条件值")
    private String value;

    @Schema(description = "与上一个条件的逻辑关系")
    private DataRuleLogicEnum logic;

    @Schema(description = "排序")
    private Integer sort;
}

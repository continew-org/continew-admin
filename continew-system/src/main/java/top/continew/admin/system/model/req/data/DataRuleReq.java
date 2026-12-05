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
import top.continew.admin.common.enums.DisEnableStatusEnum;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 数据规则修改参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "数据规则修改参数")
public class DataRuleReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "资源 ID")
    @NotNull(message = "资源不能为空")
    private Long resourceId;

    @Schema(description = "规则名称")
    @NotBlank(message = "规则名称不能为空")
    @Size(max = 64, message = "规则名称长度不能超过 {max} 个字符")
    private String name;

    @Schema(description = "描述")
    @Size(max = 255, message = "描述长度不能超过 {max} 个字符")
    private String description;

    @Schema(description = "状态")
    @NotNull(message = "状态不能为空")
    private DisEnableStatusEnum status;

    @Schema(description = "条件列表")
    @Valid
    @NotEmpty(message = "数据规则条件不能为空")
    private List<DataRuleConditionReq> conditions;
}

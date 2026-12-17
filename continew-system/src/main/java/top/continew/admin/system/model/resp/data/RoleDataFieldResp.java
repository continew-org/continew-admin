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
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataMaskTypeEnum;

import java.io.Serial;
import java.io.Serializable;

/**
 * 角色数据字段权限响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "角色数据字段权限响应参数")
public class RoleDataFieldResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "资源字段 ID")
    private Long resourceFieldId;

    @Schema(description = "字段标识")
    private String fieldKey;

    @Schema(description = "字段名称")
    private String fieldName;

    @Schema(description = "脱敏类型")
    private DataMaskTypeEnum maskType;

    @Schema(description = "是否允许写入")
    private Boolean writable;

    @Schema(description = "访问权限")
    private DataFieldAccessEnum access;
}

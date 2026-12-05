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

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 角色数据权限修改参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "角色数据权限修改参数")
public class RoleDataPermissionReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "绑定的数据规则 ID 列表")
    @NotNull(message = "数据规则列表不能为空")
    private List<Long> ruleIds;

    @Schema(description = "字段权限列表")
    @Valid
    private List<RoleDataFieldReq> fields;
}

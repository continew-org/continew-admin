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
import top.continew.admin.common.enums.DataScopeEnum;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 角色数据权限响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "角色数据权限响应参数")
public class RoleDataPermissionResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "数据范围")
    private DataScopeEnum dataScope;

    @Schema(description = "自定义数据范围的部门 ID 列表")
    private List<Long> deptIds;

    @Schema(description = "自定义数据范围的部门选择是否父子节点关联")
    private Boolean deptCheckStrictly;

    @Schema(description = "数据资源列表")
    private List<DataResourceResp> resources;

    @Schema(description = "当前租户可用的数据规则列表")
    private List<DataRuleResp> rules;

    @Schema(description = "角色绑定的数据规则 ID 列表")
    private List<Long> ruleIds;

    @Schema(description = "角色字段权限列表")
    private List<RoleDataFieldResp> fields;
}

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

package top.continew.admin.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.system.model.req.data.DataRuleReq;
import top.continew.admin.system.model.resp.data.DataResourceResp;
import top.continew.admin.system.model.resp.data.DataRuleResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 数据规则管理 API
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Tag(name = "数据规则管理 API")
@Validated
@RestController
@RequiredArgsConstructor
public class DataRuleController {

    private final DataResourceService dataResourceService;
    private final DataRuleService dataRuleService;

    /**
     * 查询全部数据资源及其字段。
     *
     * @return 数据资源列表
     */
    @Operation(summary = "查询数据资源列表", description = "查询数据资源及其可用字段")
    @SaCheckPermission("system:dataRule:list")
    @GetMapping("/system/data/resource")
    public List<DataResourceResp> listResource() {
        return dataResourceService.list();
    }

    /**
     * 查询指定资源下的数据规则列表。
     *
     * @param resourceId 资源 ID
     * @return 数据规则列表
     */
    @Operation(summary = "查询数据规则列表", description = "查询数据规则列表")
    @Parameter(name = "resourceId", description = "资源 ID", example = "1", in = ParameterIn.QUERY)
    @SaCheckPermission("system:dataRule:list")
    @GetMapping("/system/data/rule")
    public List<DataRuleResp> listRule(
        @RequestParam(value = "resourceId", required = false) Long resourceId) {
        return dataRuleService.list(resourceId);
    }

    @Operation(summary = "查询数据规则详情", description = "查询数据规则详情")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:dataRule:list")
    @GetMapping("/system/data/rule/{id}")
    public DataRuleResp getRule(@PathVariable("id") Long id) {
        return dataRuleService.get(id);
    }

    /**
     * 创建数据规则并返回规则 ID。
     *
     * @param req 规则请求参数
     * @return 新建规则 ID
     */
    @Operation(summary = "新增数据规则", description = "新增数据规则")
    @SaCheckPermission("system:dataRule:create")
    @PostMapping("/system/data/rule")
    public Long createRule(@RequestBody @Valid DataRuleReq req) {
        return dataRuleService.create(req);
    }

    /**
     * 更新指定数据规则。
     *
     * @param id 规则 ID
     * @param req 规则请求参数
     */
    @Operation(summary = "修改数据规则", description = "修改数据规则")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:dataRule:update")
    @PutMapping("/system/data/rule/{id}")
    public void updateRule(@PathVariable("id") Long id, @RequestBody @Valid DataRuleReq req) {
        dataRuleService.update(req, id);
    }

    /**
     * 批量删除数据规则。
     *
     * @param ids 规则 ID 集合
     */
    @Operation(summary = "删除数据规则", description = "删除数据规则")
    @SaCheckPermission("system:dataRule:delete")
    @DeleteMapping("/system/data/rule")
    public void deleteRule(
        @RequestBody @NotEmpty(message = "{validation.dataRule.ids.required}") List<Long> ids) {
        dataRuleService.delete(ids);
    }
}

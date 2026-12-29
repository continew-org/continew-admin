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
import cn.dev33.satoken.annotation.SaMode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.system.model.query.DeptQuery;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.service.DeptService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

import java.util.List;

/**
 * 部门管理 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "部门管理 API")
@RestController
@CrudRequestMapping(value = "/system/dept",
    api = {Api.TREE, Api.GET, Api.CREATE, Api.UPDATE, Api.BATCH_DELETE,
        Api.EXPORT, Api.TREE_DICT})
public class DeptController
    extends BaseController<DeptService, DeptResp, DeptResp, DeptQuery, DeptReq> {

    /**
     * 查询用户分配时可选的部门树。
     *
     * @return 可管理部门树列表
     */
    @Operation(summary = "查询目标组织树", description = "查询当前用户新增或移动部门时可选择的目标组织树")
    @SaCheckPermission(value = {"system:dept:create", "system:dept:update"}, mode = SaMode.OR)
    @GetMapping("/target/tree")
    public List<DeptResp> listTargetTree() {
        return baseService.listManageableDeptTree(DataResourceConstants.DEPT);
    }
}

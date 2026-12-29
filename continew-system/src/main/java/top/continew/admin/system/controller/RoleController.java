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
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.lang.tree.Tree;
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
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.system.model.query.RoleQuery;
import top.continew.admin.system.model.query.RoleUserQuery;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.model.req.RoleReq;
import top.continew.admin.system.model.req.data.RoleDataPermissionReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.model.resp.data.RoleDataPermissionResp;
import top.continew.admin.system.model.resp.role.RoleDetailResp;
import top.continew.admin.system.model.resp.role.RolePermissionResp;
import top.continew.admin.system.model.resp.role.RoleResp;
import top.continew.admin.system.model.resp.role.RoleUserResp;
import top.continew.admin.system.service.DataRuleService;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * 角色管理 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "角色管理 API")
@Validated
@RestController
@RequiredArgsConstructor
@CrudRequestMapping(value = "/system/role",
    api = {Api.LIST, Api.GET, Api.CREATE, Api.UPDATE, Api.BATCH_DELETE,
        Api.DICT})
public class RoleController
    extends BaseController<RoleService, RoleResp, RoleDetailResp, RoleQuery, RoleReq> {

    private final UserRoleService userRoleService;
    private final MenuService menuService;
    private final DataRuleService dataRuleService;
    private final DeptService deptService;

    /**
     * 查询当前租户的部门树。
     *
     * @return 部门树列表
     */
    @Operation(summary = "查询角色数据权限部门树", description = "查询角色数据权限配置可选的当前租户部门树")
    @SaCheckPermission("system:role:dataPermission")
    @GetMapping("/dept/tree")
    public List<DeptResp> listDeptTree() {
        return deptService.listTenantDeptTree();
    }

    @Operation(summary = "查询数据权限", description = "查询角色数据权限")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:role:dataPermission")
    @GetMapping("/{id}/dataPermission")
    public RoleDataPermissionResp getDataPermission(@PathVariable("id") Long id) {
        return dataRuleService.getRolePermission(id);
    }

    /**
     * 更新指定角色的数据权限配置。
     *
     * @param id 角色 ID
     * @param req 角色数据权限请求
     */
    @Operation(summary = "修改数据权限", description = "修改角色数据范围、数据规则和字段权限")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:role:dataPermission")
    @PutMapping("/{id}/dataPermission")
    public void updateDataPermission(@PathVariable("id") Long id,
        @RequestBody @Valid RoleDataPermissionReq req) {
        dataRuleService.updateRolePermission(id, req);
    }

    /**
     * 查询角色可分配的功能权限树。
     *
     * @return 权限树列表
     */
    @Operation(summary = "查询角色权限树列表", description = "查询角色权限树列表")
    @SaCheckPermission("system:role:updatePermission")
    @GetMapping("/permission/tree")
    public List<RolePermissionResp> listPermissionTree() {
        List<Tree<Long>> permissionTrees = menuService.tree(null, null, false);
        return BeanUtil.copyToList(permissionTrees, RolePermissionResp.class);
    }

    /**
     * 更新指定角色的功能权限。
     *
     * @param id 角色 ID
     * @param req 角色权限请求
     */
    @Operation(summary = "修改权限", description = "修改角色的功能权限")
    @SaCheckPermission("system:role:updatePermission")
    @PutMapping("/{id}/permission")
    public void updatePermission(@PathVariable("id") Long id,
        @RequestBody @Valid RolePermissionUpdateReq req) {
        baseService.updatePermission(id, req);
    }

    /**
     * 分页查询指定角色下的用户。
     *
     * @param id 角色 ID
     * @param query 角色用户查询条件
     * @param pageQuery 分页查询参数
     * @return 角色用户分页结果
     */
    @Operation(summary = "分页查询关联用户", description = "分页查询角色关联的用户列表")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:role:list")
    @GetMapping("/{id}/user")
    public PageResp<RoleUserResp> pageUser(@PathVariable("id") Long id,
        @Valid RoleUserQuery query,
        @Valid PageQuery pageQuery) {
        query.setRoleId(id);
        return userRoleService.pageUser(query, pageQuery);
    }

    /**
     * 将指定角色分配给多个用户。
     *
     * @param id 角色 ID
     * @param userIds 用户 ID 列表
     */
    @Operation(summary = "分配用户", description = "批量分配角色给用户")
    @SaCheckPermission("system:role:assign")
    @PostMapping("/{id}/user")
    public void assignToUsers(@PathVariable("id") Long id,
        @RequestBody @NotEmpty(message = "{validation.user.ids.required}") List<Long> userIds) {
        baseService.assignToUsers(id, userIds);
    }

    /**
     * 解除角色与用户关联。
     *
     * @param userRoleIds 用户角色关联 ID 列表
     */
    @Operation(summary = "取消分配用户", description = "批量取消分配角色给用户")
    @SaCheckPermission("system:role:unassign")
    @DeleteMapping("/user")
    public void unassignFromUsers(
        @RequestBody @NotEmpty(message = "{validation.users.required}") List<Long> userRoleIds) {
        userRoleService.deleteByIds(userRoleIds);
    }

    /**
     * 查询指定角色可见范围内的用户 ID。
     *
     * @param id 角色 ID
     * @return 用户 ID 列表
     */
    @Operation(summary = "查询关联用户ID", description = "查询角色关联的用户ID列表")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:role:list")
    @GetMapping("/{id}/user/id")
    public List<Long> listUserId(@PathVariable("id") Long id) {
        return userRoleService.listScopedUserIdByRoleId(id);
    }
}

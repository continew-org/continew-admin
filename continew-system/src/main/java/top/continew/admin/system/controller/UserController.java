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
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.system.model.query.UserQuery;
import top.continew.admin.system.model.req.user.UserImportReq;
import top.continew.admin.system.model.req.user.UserPasswordResetReq;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.req.user.UserRoleUpdateReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.model.resp.user.UserDetailResp;
import top.continew.admin.system.model.resp.user.UserImportParseResp;
import top.continew.admin.system.model.resp.user.UserImportResp;
import top.continew.admin.system.model.resp.user.UserResp;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.util.List;

/**
 * 用户管理 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "用户管理 API")
@Validated
@RestController
@RequiredArgsConstructor
@CrudRequestMapping(value = "/system/user",
    api = {Api.PAGE, Api.LIST, Api.GET, Api.CREATE, Api.UPDATE,
        Api.BATCH_DELETE, Api.EXPORT, Api.DICT})
public class UserController
    extends BaseController<UserService, UserResp, UserDetailResp, UserQuery, UserReq> {

    private final DeptService deptService;
    private final DataFieldPermissionService dataFieldPermissionService;

    /**
     * 查询用户分配时可选的部门树。
     *
     * @return 可管理部门树列表
     */
    @Operation(summary = "查询用户目标组织树", description = "查询当前用户新增或迁移用户时可选择的目标组织树")
    @SaCheckPermission(value = {"system:user:create", "system:user:update"}, mode = SaMode.OR)
    @GetMapping("/dept/tree")
    public List<DeptResp> listDeptTargetTree() {
        return deptService.listManageableDeptTree(DataResourceConstants.USER);
    }

    /**
     * 查询当前用户对用户资源的字段权限。
     *
     * @return 字段权限列表
     */
    @Operation(summary = "查询用户字段权限", description = "查询当前主体在用户资源的有效字段权限")
    @SaCheckPermission(value = {"system:user:create", "system:user:update"}, mode = SaMode.OR)
    @GetMapping("/field/permission")
    public List<DataFieldPermissionResp> listFieldPermissions() {
        return dataFieldPermissionService.listFieldPermissions(DataResourceConstants.USER);
    }

    /**
     * 下载用户导入模板到响应流。
     *
     * @param response 响应对象
     * @throws IOException 写入响应流失败时抛出
     */
    @Operation(summary = "下载导入模板", description = "下载导入模板")
    @SaCheckPermission("system:user:import")
    @GetMapping(value = "/import/template", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    public void downloadImportTemplate(HttpServletResponse response) throws IOException {
        baseService.downloadImportTemplate(response);
    }

    /**
     * 解析用户导入文件，文件为空时拒绝。
     *
     * @param file 导入文件
     * @return 导入解析结果
     */
    @Operation(summary = "解析导入数据", description = "解析导入数据")
    @SaCheckPermission("system:user:import")
    @PostMapping("/import/parse")
    public UserImportParseResp parseImport(
        @RequestPart @NotNull(message = "{validation.file.required}") MultipartFile file) {
        AdminMessages.reject(file.isEmpty(), "validation.file.required");
        return baseService.parseImport(file);
    }

    /**
     * 导入数据
     *
     * @param req 导入信息
     * @return 导入结果
     */
    @Operation(summary = "导入数据", description = "导入数据")
    @SaCheckPermission("system:user:import")
    @PostMapping(value = "/import")
    public UserImportResp importUser(@RequestBody @Valid UserImportReq req) {
        return baseService.importUser(req);
    }

    /**
     * 重置密码
     *
     * @param req 新密码
     * @param id 用户 ID
     */
    @Operation(summary = "重置密码", description = "重置用户登录密码")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:user:resetPwd")
    @PatchMapping("/{id}/password")
    public void resetPassword(@RequestBody @Valid UserPasswordResetReq req,
        @PathVariable Long id) {
        String newPassword =
            SecureUtils.decryptPasswordByRsaPrivateKey(req.getNewPassword(),
                "auth.password.newDecryptFailed", true);
        req.setNewPassword(newPassword);
        baseService.resetPassword(req, id);
    }

    /**
     * 更新用户角色。
     *
     * @param req 用户角色请求
     * @param id 用户 ID
     */
    @Operation(summary = "分配角色", description = "为用户新增或移除角色")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @SaCheckPermission("system:user:updateRole")
    @PatchMapping("/{id}/role")
    public void updateRole(@RequestBody @Valid UserRoleUpdateReq req, @PathVariable Long id) {
        baseService.updateRole(req, id);
    }
}

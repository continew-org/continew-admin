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
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.query.FileQuery;
import top.continew.admin.system.model.req.FileReq;
import top.continew.admin.system.model.resp.file.FileDirCalcSizeResp;
import top.continew.admin.system.model.resp.file.FileResp;
import top.continew.admin.system.model.resp.file.FileStatisticsResp;
import top.continew.admin.system.model.resp.file.FileUploadConfigResp;
import top.continew.admin.system.model.resp.file.FileUploadProgressResp;
import top.continew.admin.system.model.resp.file.FileUploadResp;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.StorageService;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;
import top.continew.starter.extension.crud.model.resp.IdResp;
import top.continew.starter.log.annotation.Log;
import top.continew.starter.storage.domain.model.resp.FileInfo;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;

/**
 * 文件管理 API
 *
 * @author Charles7c
 * @since 2.2.0
 */
@Tag(name = "文件管理 API")
@Validated
@RestController
@RequiredArgsConstructor
@CrudRequestMapping(value = "/system/file", api = {Api.PAGE, Api.UPDATE, Api.BATCH_DELETE})
public class FileController
    extends BaseController<FileService, FileResp, FileResp, FileQuery, FileReq> {

    private final StorageService storageService;

    /**
     * 上传文件
     * <p>
     * 公共上传文件请使用 {@link CommonController#upload}
     * </p>
     *
     * @param file         文件
     * @param parentPath   上级目录
     * @param uploadTaskId 上传任务 ID
     * @return 文件上传响应参数
     * @throws IOException /
     */
    @Operation(summary = "上传文件", description = "上传文件")
    @Parameter(name = "parentPath", description = "上级目录（默认：/yyyy/MM/dd）", example = "/",
        in = ParameterIn.QUERY)
    @SaCheckPermission("system:file:upload")
    @PostMapping("/upload")
    public FileUploadResp upload(
        @NotNull(message = "{validation.file.required}") @RequestPart MultipartFile file,
        @RequestParam(required = false) String parentPath,
        @RequestParam(required = false) String uploadTaskId) throws IOException {
        AdminMessages.reject(file.isEmpty(), "validation.file.required");
        FileInfo fileInfo = baseService.upload(file, parentPath, null, uploadTaskId);
        return FileUploadResp.builder()
            .id(fileInfo.getFileId())
            .url(fileInfo.getUrl())
            .thUrl(fileInfo.getThumbnailPath())
            .metadata(fileInfo.getMetadata())
            .build();
    }

    @Log(ignore = true)
    @Operation(summary = "查询默认存储上传配置", description = "查询默认存储上传配置（生效值）")
    @SaCheckPermission("system:file:upload")
    @GetMapping("/upload/config/default")
    public FileUploadConfigResp getDefaultUploadConfig() {
        return storageService.getDefaultUploadConfig();
    }

    @Log(ignore = true)
    @Operation(summary = "查询单文件上传进度", description = "根据上传任务 ID 查询单文件上传进度")
    @SaCheckPermission("system:file:upload")
    @GetMapping("/upload/progress/{uploadTaskId}")
    public FileUploadProgressResp getUploadProgress(@PathVariable String uploadTaskId) {
        return baseService.getUploadProgress(uploadTaskId);
    }

    /**
     * 创建目录并返回目录 ID，父路径为空时拒绝。
     *
     * @param req 目录创建请求
     * @return 目录 ID 响应
     */
    @Operation(summary = "创建文件夹", description = "创建文件夹")
    @SaCheckPermission("system:file:createDir")
    @PostMapping("/dir")
    public IdResp<Long> createDir(@RequestBody @Valid FileReq req) {
        AdminMessages.reject(StrUtil.isBlank(req.getParentPath()), "system.file.parentRequired");
        return new IdResp<>(baseService.createDir(req));
    }

    /**
     * 统计指定目录占用的文件大小。
     *
     * @param id 目录 ID
     * @return 目录大小统计响应
     */
    @Operation(summary = "计算文件夹大小", description = "计算文件夹大小")
    @SaCheckPermission("system:file:calcDirSize")
    @GetMapping("/dir/{id}/size")
    public FileDirCalcSizeResp calcDirSize(@PathVariable Long id) {
        return new FileDirCalcSizeResp(baseService.calcDirSize(id));
    }

    /**
     * 查询文件管理统计数据。
     *
     * @return 文件统计响应
     */
    @Log(ignore = true)
    @Operation(summary = "查询文件资源统计", description = "查询文件资源统计")
    @SaCheckPermission("system:file:list")
    @GetMapping("/statistics")
    public FileStatisticsResp statistics() {
        return baseService.statistics();
    }

    /**
     * 按文件哈希快速检查文件是否已存在并返回记录。
     *
     * @param fileHash 文件哈希值
     * @return 已存在的文件响应
     */
    @Log(ignore = true)
    @Operation(summary = "检测文件是否存在", description = "检测文件是否存在")
    @SaCheckPermission("system:file:check")
    @GetMapping("/check")
    public FileResp checkFile(String fileHash) {
        return baseService.check(fileHash);
    }
}

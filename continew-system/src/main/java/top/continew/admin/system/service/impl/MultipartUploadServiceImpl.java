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

package top.continew.admin.system.service.impl;

import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.FileTypeEnum;
import top.continew.admin.system.mapper.FileMapper;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.model.req.MultipartUploadCreateReq;
import top.continew.admin.system.model.resp.file.MultipartUploadCreateResp;
import top.continew.admin.system.model.resp.file.MultipartUploadPartResp;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.MultipartUploadService;
import top.continew.admin.system.service.StorageService;
import top.continew.admin.system.util.FileNameGenerator;
import top.continew.admin.system.util.StoragePathValidator;
import top.continew.admin.system.util.UploadOwnershipUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.storage.core.FileStorageService;
import top.continew.starter.storage.domain.model.req.MultipartUploadInitReq;
import top.continew.starter.storage.domain.model.resp.FileInfo;
import top.continew.starter.storage.domain.model.resp.MultipartInitResp;
import top.continew.starter.storage.domain.model.resp.MultipartUploadResp;

import java.io.IOException;
import java.util.List;

/**
 * 分片上传业务实现
 *
 * @author KAI
 * @since 4.1.0
 */
@Service
@RequiredArgsConstructor
public class MultipartUploadServiceImpl implements MultipartUploadService {

    private static final String INVALID_UPLOAD_ID = "system.file.invalidUploadId";

    private final StorageService storageService;
    private final FileStorageService fileStorageService;
    private final FileService fileService;
    private final FileMapper fileMapper;

    @Override
    public MultipartUploadCreateResp initMultipartUpload(
        MultipartUploadCreateReq createReq) {
        UploadOwnershipUtils.requireOwner();
        // 校验文件扩展名是否在白名单内，防止任意类型文件上传（如 .jsp/.html 等）
        String extName = FileUtil.extName(createReq.getFileName()).toLowerCase();
        List<String> allExtensions = FileTypeEnum.getAllExtensions();
        FileTypeEnum fileType = FileTypeEnum.getByExtension(extName);
        if (fileType == FileTypeEnum.UNKNOWN) {
            throw AdminMessages.business("system.file.unsupportedType", String
                .join(StringConstants.COMMA, allExtensions));
        }
        // 校验上级目录路径与文件名，防止通过 ../ 等路径穿越将文件写入存储根目录之外
        StoragePathValidator.validate(createReq.getParentPath());
        StoragePathValidator.validateName(createReq.getFileName());
        StorageDO storage = storageService.getByCode(null);
        // 检测文件名是否已存在（同一目录下文件名不能重复）
        String originalFileName = createReq.getFileName();
        String parentPath = createReq.getParentPath();
        boolean exists = fileMapper.lambdaQuery()
            .eq(FileDO::getParentPath, parentPath)
            .eq(FileDO::getStorageId, storage.getId())
            .eq(FileDO::getName, originalFileName)
            .ne(FileDO::getType, FileTypeEnum.DIR)
            .exists();
        if (exists) {
            throw AdminMessages.failure(null, "system.file.nameExists", originalFileName);
        }

        fileService.createParentDir(StrUtil.blankToDefault(parentPath, StringConstants.SLASH),
            storage);

        // 落盘文件名使用唯一 ID（扩展名不变），原始文件名交给 starter 会话携带，完成上传时自动回填
        String storedFileName = FileNameGenerator.generateStoredName(originalFileName);
        MultipartUploadInitReq storageReq = new MultipartUploadInitReq();
        storageReq.setPlatform(storage.getCode());
        storageReq.setBucket(storage.getBucketName());
        storageReq.setFileName(storedFileName);
        storageReq.setFileSize(createReq.getFileSize());
        storageReq.setFileMd5(createReq.getFileMd5());
        storageReq.setContentType(createReq.getContentType());
        storageReq.setParentPath(StrUtil.blankToDefault(parentPath, StringConstants.SLASH));
        storageReq.setMetadata(createReq.getMetaData());
        MultipartInitResp initResp = fileStorageService.initMultipartUpload(storageReq);
        return this.toAdminInitResp(initResp);
    }

    @Override
    public MultipartUploadPartResp uploadPart(MultipartFile file, String uploadId,
        Integer partNumber,
        String path) {
        if (!UploadOwnershipUtils.isOwnedUploadId(uploadId)) {
            throw AdminMessages.failure(null, INVALID_UPLOAD_ID, uploadId);
        }
        MultipartInitResp session = fileStorageService.getMultipartSession(uploadId);
        if (session == null) {
            throw AdminMessages.failure(null, INVALID_UPLOAD_ID, uploadId);
        }
        validatePartSize(file, session, partNumber);
        String sessionPath = session.getPath();
        if (StrUtil.isBlank(sessionPath)) {
            // 会话未携带路径时才会回退到调用方传入的 path，此处校验这个不可信入参
            StoragePathValidator.validate(path);
        }
        String targetPath = StrUtil.blankToDefault(sessionPath, path);
        try {
            MultipartUploadResp resp =
                fileStorageService
                    .uploadPart(session.getPlatform(), session
                        .getBucket(), normalizeStoragePath(targetPath), uploadId, partNumber,
                        file.getInputStream());
            return this.toAdminUploadResp(resp);
        } catch (IOException e) {
            throw AdminMessages.failure(e, "system.file.uploadPartFailed", e.getMessage());
        }
    }

    @Override
    public FileDO completeMultipartUpload(String uploadId) {
        if (!UploadOwnershipUtils.isOwnedUploadId(uploadId)) {
            throw AdminMessages.failure(null, INVALID_UPLOAD_ID, uploadId);
        }
        MultipartInitResp session = fileStorageService.getMultipartSession(uploadId);
        if (session == null) {
            throw AdminMessages.failure(null, INVALID_UPLOAD_ID, uploadId);
        }
        FileInfo fileInfo = fileStorageService.completeMultipartUpload(uploadId, null);
        StorageDO storage = storageService.getByCode(session.getPlatform());
        FileDO file = fileMapper.lambdaQuery()
            .eq(FileDO::getStorageId, storage.getId())
            .eq(FileDO::getPath, StringConstants.SLASH + normalizeStoragePath(session.getPath()))
            .one();
        if (file != null) {
            return file;
        }
        // 兼容兜底：记录器未完成落库时补录，原始文件名已由 starter 从会话回填到 fileInfo
        FileDO fallback = new FileDO(fileInfo);
        fallback.setStorageId(storage.getId());
        fallback.setType(FileTypeEnum.getByExtension(FileUtil.extName(fallback.getName())));
        fileService.save(fallback);
        return fallback;
    }

    @Override
    public void cancelMultipartUpload(String uploadId) {
        UploadOwnershipUtils.withOwnedUploadId(uploadId, () -> {
            MultipartInitResp session = fileStorageService.getMultipartSession(uploadId);
            if (session == null) {
                throw AdminMessages.failure(null, INVALID_UPLOAD_ID, uploadId);
            }
            fileStorageService.abortMultipartUpload(session.getPlatform(), session.getBucket(),
                session.getPath(), uploadId);
        });
    }

    /**
     * 将存储侧分片初始化结果转换为管理端响应。
     *
     * @param source 存储侧分片初始化响应
     * @return 管理端分片初始化响应
     */
    private MultipartUploadCreateResp toAdminInitResp(MultipartInitResp source) {
        MultipartUploadCreateResp target = new MultipartUploadCreateResp();
        target.setFileId(source.getFileId());
        target.setUploadId(source.getUploadId());
        target.setBucket(source.getBucket());
        target.setPlatform(source.getPlatform());
        target.setFileName(source.getFileName());
        target.setOriginalFileName(source.getOriginalFileName());
        target.setFileMd5(source.getFileMd5());
        target.setFileSize(source.getFileSize());
        target.setExtension(source.getExtension());
        target.setContentType(source.getContentType());
        target.setParentPath(source.getParentPath());
        target.setPath(StringConstants.SLASH + normalizeStoragePath(source.getPath()));
        target.setPartSize(source.getPartSize());
        target.setUploadedPartNumbers(source.getUploadedPartNumbers());
        return target;
    }

    /**
     * 将存储侧分片上传结果转换为管理端响应。
     *
     * @param source 存储侧分片上传响应
     * @return 管理端分片上传响应
     */
    private MultipartUploadPartResp toAdminUploadResp(
        MultipartUploadResp source) {
        MultipartUploadPartResp target = new MultipartUploadPartResp();
        target.setPartNumber(source.getPartNumber());
        target.setPartETag(source.getPartETag());
        target.setPartSize(source.getPartSize());
        target.setSuccess(source.isSuccess());
        target.setErrorMessage(source.getErrorMessage());
        return target;
    }

    /**
     * 基于分片会话固化参数校验当前分片大小一致性。
     *
     * <p>
     * 规则：
     * </p>
     * <p>
     * 1. 分片序号必须在合法区间（1..totalParts）
     * </p>
     * <p>
     * 2. 非最后一片大小必须等于会话 partSize
     * </p>
     * <p>
     * 3. 最后一片大小必须等于剩余字节数（支持整除时等于 partSize）
     * </p>
     *
     * @param file       当前上传分片
     * @param session    分片上传会话
     * @param partNumber 分片序号
     */
    private void validatePartSize(MultipartFile file, MultipartInitResp session,
        Integer partNumber) {
        if (partNumber == null || partNumber < 1) {
            throw AdminMessages.failure(null, "system.file.invalidPart", partNumber);
        }
        Long sessionPartSize = session.getPartSize();
        Long sessionFileSize = session.getFileSize();
        if (sessionPartSize == null || sessionPartSize <= 0 || sessionFileSize == null
            || sessionFileSize <= 0) {
            return;
        }
        long partSize = sessionPartSize;
        long fileSize = sessionFileSize;
        long totalParts = (fileSize + partSize - 1) / partSize;
        if (partNumber > totalParts) {
            throw AdminMessages.failure(null, "system.file.partOutOfRange", partNumber);
        }
        long expectedPartSize =
            partNumber < totalParts ? partSize : fileSize - (totalParts - 1) * partSize;
        long actualPartSize = file.getSize();
        if (actualPartSize != expectedPartSize) {
            throw AdminMessages.failure(null, "system.file.partSizeMismatch", partNumber,
                expectedPartSize, actualPartSize);
        }
    }

    /**
     * 统一存储路径分隔符并移除前缀斜杠。
     *
     * @param path 存储路径
     * @return 规范化后的路径
     */
    private String normalizeStoragePath(String path) {
        return StrUtil.removePrefix(path.replace("\\", StringConstants.SLASH)
            .replaceAll("/+", StringConstants.SLASH), StringConstants.SLASH);
    }
}

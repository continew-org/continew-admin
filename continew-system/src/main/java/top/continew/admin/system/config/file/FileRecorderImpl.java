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

package top.continew.admin.system.config.file;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.core.util.URLUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.constant.MultipartUploadConstants;
import top.continew.admin.system.mapper.FileMapper;
import top.continew.admin.system.mapper.StorageMapper;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.model.resp.file.MultipartUploadCreateResp;
import top.continew.admin.system.util.UploadOwnershipUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.core.util.UrlUtils;
import top.continew.starter.storage.core.FileStorageService;
import top.continew.starter.storage.domain.model.resp.FileInfo;
import top.continew.starter.storage.domain.model.resp.FilePartInfo;
import top.continew.starter.storage.domain.model.resp.MultipartInitResp;
import top.continew.starter.storage.service.FileRecorder;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 文件记录实现类
 *
 * @author Charles7c
 * @since 2.2.0
 */
@Slf4j
@Component
public class FileRecorderImpl implements FileRecorder {

    private final FileMapper fileMapper;
    private final StorageMapper storageMapper;
    private final FileStorageService fileStorageService;

    /**
     * 构造文件记录实现
     *
     * @param fileMapper         文件 Mapper
     * @param storageMapper      存储 Mapper
     * @param fileStorageService 文件存储服务（延迟注入以避免与 FileRecorder 构造环）
     */
    public FileRecorderImpl(FileMapper fileMapper, StorageMapper storageMapper,
        @Lazy FileStorageService fileStorageService) {
        this.fileMapper = fileMapper;
        this.storageMapper = storageMapper;
        this.fileStorageService = fileStorageService;
    }

    @Override
    public boolean save(FileInfo fileInfo) {
        // 分片初始化阶段不落库，只记录分片会话和分片信息
        if ("UPLOADING".equalsIgnoreCase(fileInfo.getMetadata() != null
            ? fileInfo.getMetadata().get("status")
            : null)) {
            return true;
        }
        StorageDO storage = this.getStorageByPlatform(fileInfo.getPlatform());
        if (storage == null) {
            return true;
        }
        FileDO file = new FileDO(fileInfo);
        file.setStorageId(storage.getId());
        boolean saved = fileMapper.insert(file) > 0;
        fileInfo.setFileId(String.valueOf(file.getId()));
        if (!UrlUtils.isHttpUrl(fileInfo.getUrl())) {
            String prefix = storage.getUrlPrefix();
            String url = URLUtil.normalize(prefix + fileInfo.getPath(), false, true);
            fileInfo.setUrl(url);
            if (StrUtil.isNotBlank(fileInfo.getThumbnailPath())
                && !UrlUtils.isHttpUrl(fileInfo.getThumbnailPath())) {
                fileInfo.setThumbnailPath(
                    URLUtil.normalize(prefix + fileInfo.getThumbnailPath(), false, true));
            }
        }
        return saved;
    }

    @Override
    public FileInfo getByUrl(String url) {
        FileDO file = this.getFileByUrl(url);
        if (file == null) {
            return null;
        }
        StorageDO storage =
            storageMapper.lambdaQuery().eq(StorageDO::getId, file.getStorageId()).one();
        return file.toFileInfo(storage);
    }

    @Override
    public boolean delete(String platform, String path) {
        StorageDO storage = this.getStorageByPlatform(platform);
        if (storage == null) {
            return true;
        }
        String normalizedPath = StrUtil.prependIfMissing(path, StringConstants.SLASH);
        FileDO file = fileMapper.lambdaQuery()
            .eq(FileDO::getStorageId, storage.getId())
            .eq(FileDO::getPath, normalizedPath)
            .one();
        if (file == null) {
            return true;
        }
        return fileMapper.lambdaUpdate().eq(FileDO::getId, file.getId()).remove();
    }

    @Override
    public boolean update(FileInfo fileInfo) {
        StorageDO storage = this.getStorageByPlatform(fileInfo.getPlatform());
        if (storage == null) {
            return false;
        }
        FileDO file = new FileDO(fileInfo);
        file.setStorageId(storage.getId());
        FileDO existFile = fileMapper.lambdaQuery()
            .eq(FileDO::getStorageId, storage.getId())
            .eq(FileDO::getPath, file.getPath())
            .one();
        if (existFile == null) {
            fileMapper.insert(file);
            fileInfo.setFileId(String.valueOf(file.getId()));
            return true;
        } else {
            // 完成分片时原始文件名已由 starter 从会话回填；为空时沿用已有展示名，避免用存储名覆盖
            if (StrUtil.isBlank(fileInfo.getOriginalFileName()) && StrUtil.isNotBlank(existFile
                .getOriginalName())) {
                file.setOriginalName(existFile.getOriginalName());
            }
            file.setId(existFile.getId());
            boolean updated = fileMapper.updateById(file) > 0;
            fileInfo.setFileId(String.valueOf(existFile.getId()));
            return updated;
        }
    }

    @Override
    public void saveFilePart(FilePartInfo filePartInfo) {
        if (!UploadOwnershipUtils.isOwnedUploadId(filePartInfo.getUploadId())) {
            throw AdminMessages.business("system.file.invalidUploadId", filePartInfo.getUploadId());
        }
        String key = MultipartUploadConstants.MULTIPART_PARTS_PREFIX + filePartInfo.getUploadId();
        String partKey = filePartInfo.getPartNumber().toString();
        try {
            RedisUtils.hSet(key, partKey, JSONUtil.toJsonStr(filePartInfo));
            RedisUtils.expire(key, Duration.ofHours(MultipartUploadConstants.DEFAULT_EXPIRE_HOURS));
            log.debug("缓存分片信息: uploadId={}, partNumber={}", filePartInfo.getUploadId(), partKey);
        } catch (Exception e) {
            log.error("缓存分片信息失败: uploadId={}, partNumber={}", filePartInfo.getUploadId(), partKey,
                e);
            throw new RuntimeException("缓存分片信息失败", e);
        }
    }

    @Override
    public List<FilePartInfo> getFileParts(String fileId) {
        if (!UploadOwnershipUtils.isOwnedUploadId(fileId)) {
            return new ArrayList<>();
        }
        String key = MultipartUploadConstants.MULTIPART_PARTS_PREFIX + fileId;
        try {
            Map<String, Object> partJsons = RedisUtils.hGetAll(key);
            if (CollUtil.isEmpty(partJsons)) {
                return new ArrayList<>();
            }
            return partJsons.values()
                .stream()
                .map(value -> JSONUtil.toBean(value.toString(), FilePartInfo.class))
                .sorted(Comparator.comparing(FilePartInfo::getPartNumber))
                .toList();
        } catch (Exception e) {
            log.error("获取分片列表失败: uploadId={}", fileId, e);
            return new ArrayList<>();
        }
    }

    @Override
    public void deleteFileParts(String fileId) {
        if (!UploadOwnershipUtils.isOwnedUploadId(fileId)) {
            return;
        }
        try {
            RedisUtils.delete(MultipartUploadConstants.MULTIPART_PARTS_PREFIX + fileId);
            log.debug("删除所有分片信息: uploadId={}", fileId);
        } catch (Exception e) {
            log.error("删除所有分片信息失败: uploadId={}", fileId, e);
        }
    }

    @Override
    public String getUploadIdByMd5(String md5) {
        String md5Key = UploadOwnershipUtils.resolveUploadIdMappingKey(md5);
        if (md5Key == null) {
            return null;
        }
        try {
            return RedisUtils.hGet(md5Key, "uploadId");
        } catch (Exception e) {
            log.error("根据MD5获取uploadId失败: md5={}", md5, e);
            return null;
        }
    }

    @Override
    public void setMd5Mapping(String md5, String uploadId) {
        String md5Key = UploadOwnershipUtils.buildUploadIdMappingKey(md5);
        try {
            RedisUtils.hSet(md5Key, "uploadId", uploadId);
            RedisUtils.expire(md5Key,
                Duration.ofHours(MultipartUploadConstants.DEFAULT_EXPIRE_HOURS));
            log.debug("缓存MD5映射: md5={}, uploadId={}", md5, uploadId);
        } catch (Exception e) {
            log.error("缓存MD5映射失败: md5={}, uploadId={}", md5, uploadId, e);
            throw new RuntimeException("缓存MD5映射失败", e);
        }
    }

    @Override
    public void deleteMd5Mapping(String md5) {
        String md5Key = UploadOwnershipUtils.resolveUploadIdMappingKey(md5);
        if (md5Key == null) {
            return;
        }
        try {
            RedisUtils.delete(md5Key);
            log.debug("删除MD5映射: md5={}", md5);
        } catch (Exception e) {
            log.error("删除MD5映射失败: md5={}", md5, e);
        }
    }

    @Override
    public void saveMultipartSession(String uploadId, MultipartInitResp initResp,
        Map<String, String> metadata) {
        String key = MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId;
        String metadataKey = MultipartUploadConstants.MULTIPART_METADATA_PREFIX + uploadId;
        boolean ownerCreated = UploadOwnershipUtils.bindMultipartOwner(uploadId);
        try {
            MultipartUploadCreateResp target = toCreateResp(initResp);
            String sessionJson = JSONUtil.toJsonStr(target);
            RedisUtils.set(key, sessionJson, Duration
                .ofHours(MultipartUploadConstants.DEFAULT_EXPIRE_HOURS));
            if (metadata != null && !metadata.isEmpty()) {
                for (Map.Entry<String, String> entry : metadata.entrySet()) {
                    RedisUtils.hSet(metadataKey, entry.getKey(), entry.getValue());
                }
                RedisUtils.expire(metadataKey,
                    Duration.ofHours(MultipartUploadConstants.DEFAULT_EXPIRE_HOURS));
            }
            log.debug("缓存分片上传信息: uploadId={}", uploadId);
        } catch (Exception e) {
            log.error("缓存分片上传信息失败，执行回滚: uploadId={}", uploadId, e);
            this.rollbackMultipartSession(uploadId, initResp, key, metadataKey, ownerCreated);
            throw new RuntimeException("缓存分片上传信息失败", e);
        }
    }

    private void rollbackMultipartSession(String uploadId, MultipartInitResp initResp, String key,
        String metadataKey, boolean ownerCreated) {
        this.deleteRedisKeyQuietly(key, uploadId);
        this.deleteRedisKeyQuietly(metadataKey, uploadId);
        if (ownerCreated) {
            try {
                UploadOwnershipUtils.deleteMultipartOwner(uploadId);
            } catch (Exception e) {
                log.warn("回滚分片归属失败: uploadId={}", uploadId, e);
            }
        }
        if (fileStorageService == null || initResp == null || StrUtil.isBlank(initResp
            .getPlatform())) {
            return;
        }
        try {
            fileStorageService.abortMultipartUpload(initResp.getPlatform(),
                initResp.getBucket(), initResp.getPath(), uploadId);
        } catch (Exception e) {
            log.warn("回滚存储分片上传失败: uploadId={}", uploadId, e);
        }
    }

    private void deleteRedisKeyQuietly(String key, String uploadId) {
        try {
            RedisUtils.delete(key);
        } catch (Exception e) {
            log.warn("回滚分片 Redis 键失败: uploadId={}, key={}", uploadId, key, e);
        }
    }

    @Override
    public MultipartInitResp getMultipartSession(String uploadId) {
        if (!UploadOwnershipUtils.isOwnedUploadId(uploadId)) {
            return null;
        }
        MultipartUploadCreateResp source = null;
        try {
            Object value =
                RedisUtils.get(MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId);
            if (value != null) {
                source = JSONUtil.toBean(value
                    .toString(),
                    MultipartUploadCreateResp.class);
            }
        } catch (Exception e) {
            log.error("获取分片上传信息失败: uploadId={}", uploadId, e);
        }
        if (source == null) {
            return null;
        }
        return toInitResp(source);
    }

    /**
     * 会话转换为 Redis 存储对象
     *
     * @param source 分片上传会话
     * @return Redis 存储对象
     */
    static MultipartUploadCreateResp toCreateResp(MultipartInitResp source) {
        MultipartUploadCreateResp target = new MultipartUploadCreateResp();
        target.setFileId(source.getFileId());
        target.setUploadId(source.getUploadId());
        target.setBucket(source.getBucket());
        target.setPlatform(source.getPlatform());
        target.setFileName(source.getFileName());
        target.setOriginalFileName(source.getOriginalFileName());
        target.setFileMd5(source.getFileMd5());
        target.setFileSize(ObjectUtil.defaultIfNull(source.getFileSize(), 0L));
        target.setExtension(source.getExtension());
        target.setContentType(source.getContentType());
        target.setParentPath(source.getParentPath());
        target.setPath(source.getPath());
        target.setPartSize(source.getPartSize());
        target.setUploadedPartNumbers(source.getUploadedPartNumbers());
        return target;
    }

    /**
     * Redis 存储对象转换为会话
     *
     * @param source Redis 存储对象
     * @return 分片上传会话
     */
    static MultipartInitResp toInitResp(MultipartUploadCreateResp source) {
        MultipartInitResp target = new MultipartInitResp();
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
        target.setPath(source.getPath());
        target.setPartSize(source.getPartSize());
        target.setUploadedPartNumbers(source.getUploadedPartNumbers());
        return target;
    }

    @Override
    public void deleteMultipartSession(String uploadId) {
        if (!UploadOwnershipUtils.isOwnedUploadId(uploadId)) {
            return;
        }
        try {
            String key = MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId;
            String metadataKey = MultipartUploadConstants.MULTIPART_METADATA_PREFIX + uploadId;
            String expireKey = MultipartUploadConstants.MULTIPART_EXPIRE_PREFIX + uploadId;
            RedisUtils.delete(key);
            RedisUtils.delete(metadataKey);
            RedisUtils.delete(expireKey);
            // 会话键映射由 starter 在 cleanup 中调用 deleteSessionKeyMapping 条件删除
            UploadOwnershipUtils.deleteMultipartOwner(uploadId);
            log.debug("删除分片上传信息: uploadId={}", uploadId);
        } catch (Exception e) {
            log.error("删除分片上传信息失败: uploadId={}", uploadId, e);
        }
    }

    /**
     * 根据 URL 查询文件
     *
     * @param url URL
     * @return 文件信息
     */
    private FileDO getFileByUrl(String url) {
        LambdaQueryChainWrapper<FileDO> queryWrapper = fileMapper.lambdaQuery()
            .eq(FileDO::getName, StrUtil.subAfter(url, StringConstants.SLASH, true));
        // 非 HTTP URL 场景
        if (!UrlUtils.isHttpUrl(url)) {
            return queryWrapper
                .eq(FileDO::getPath, StrUtil.prependIfMissing(url, StringConstants.SLASH)).one();
        }
        // HTTP URL 场景
        List<FileDO> files = queryWrapper.list();
        if (CollUtil.isEmpty(files)) {
            return null;
        }
        if (files.size() == 1) {
            return files.get(0);
        }
        // 结合存储配置进行匹配
        List<StorageDO> storages =
            storageMapper.selectByIds(CollUtils.mapToList(files, FileDO::getStorageId));
        Map<Long, StorageDO> storageById = storages.stream()
            .collect(Collectors.toMap(StorageDO::getId, Function.identity(),
                (existing, replacement) -> existing));
        return files.stream().filter(file -> {
            // http://localhost:8000/file/user/avatar/6825e687db4174e7a297a5f8.png => http://localhost:8000/file/user/avatar
            String urlPrefix = StrUtil.subBefore(url, StringConstants.SLASH, true);
            // http://localhost:8000/file/ + /user/avatar => http://localhost:8000/file/user/avatar
            StorageDO storage = storageById.get(file.getStorageId());
            return urlPrefix.equals(
                URLUtil.normalize(storage.getUrlPrefix() + file.getParentPath(), false, true));
        }).findFirst().orElse(null);
    }

    private StorageDO getStorageByPlatform(String platform) {
        if (StrUtil.isBlank(platform)) {
            return null;
        }
        return storageMapper.lambdaQuery().eq(StorageDO::getCode, platform).one();
    }
}

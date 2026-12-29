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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.file.FileNameUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.FileTypeEnum;
import top.continew.admin.system.mapper.FileMapper;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.model.query.FileQuery;
import top.continew.admin.system.model.resp.file.FileResp;
import top.continew.admin.system.service.FileRecycleService;
import top.continew.admin.system.service.StorageService;
import top.continew.admin.system.util.StoragePathUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.data.util.QueryWrapperHelper;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.storage.core.FileStorageService;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 文件回收站业务实现
 *
 * @author Charles7c
 * @since 4.1.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileRecycleServiceImpl implements FileRecycleService {

    private static final int STORAGE_PATH_QUERY_BATCH_SIZE = 500;
    private static final String FILE_NOT_FOUND = "system.file.notFound";
    private static final String STORAGE_NOT_FOUND = "system.storage.notFound";

    private final FileMapper fileMapper;
    private final StorageService storageService;
    private final FileStorageService fileStorageService;

    @Override
    public PageResp<FileResp> page(FileQuery query, PageQuery pageQuery) {
        QueryWrapper<FileDO> queryWrapper = QueryWrapperHelper.build(query, pageQuery.getSort());
        Page<FileDO> page =
            fileMapper.selectPageInRecycleBin(new Page<>(pageQuery.getPage(), pageQuery
                .getSize()), queryWrapper.lambda().eq(FileDO::getDeleted, 1L));
        return PageResp.build(page, FileResp.class);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void restore(Long id) {
        FileDO file = this.getById(id);
        StorageDO storage = null;
        if (!FileTypeEnum.DIR.equals(file.getType())) {
            storage = storageService.getById(file.getStorageId());
            AdminMessages.check(storage == null, STORAGE_NOT_FOUND, file.getStorageId());
        }
        // 恢复记录，条件更新未命中时说明已被并发还原或删除
        int affected = fileMapper.restoreInRecycleBin(id, UserContextHolder.getUserId(),
            LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        AdminMessages.check(affected != 1, FILE_NOT_FOUND, id);
        if (FileTypeEnum.DIR.equals(file.getType())) {
            return;
        }
        storage = Objects.requireNonNull(storage);
        // 还原文件
        String targetPath = normalizeStoragePath(file.getPath());
        String sourcePath = normalizeStoragePath(storage.getRecycleBinPath() + targetPath);
        // 回收站中的物理文件可能仍被其他回收记录共享（如 A 的缩略图路径等于 B 的主文件
        // 路径，批量删除时只移动一次），此时采用复制而非移动，保留回收站副本供其他记录
        // 后续还原，避免其因源文件被取走而失败
        if (this.isReferencedInRecycleBin(storage, file.getPath(), file.getId())) {
            log.warn("回收站主文件 [{}] 仍被其他回收记录引用，采用复制而非移动", sourcePath);
            fileStorageService.copy(storage.getCode(), storage.getBucketName(), storage
                .getBucketName(), sourcePath, targetPath);
        } else {
            fileStorageService.move(storage.getCode(), storage.getBucketName(), storage
                .getBucketName(), sourcePath, targetPath);
        }
        // 缩略图随主文件一并移回原目录
        this.moveThumbnailBack(file, storage);
    }

    /**
     * 将缩略图从回收站目录移回原目录
     *
     * <p>
     * 历史数据可能未随主文件移入回收站，源文件不存在时跳过；缩略图路径可能同时是其他
     * 回收记录的主文件路径，仍被引用时采用复制而非移动。缩略图为附属文件，探测与复制/
     * 移动的失败均仅记录告警，不阻断主文件还原。
     * </p>
     *
     * @param file    文件
     * @param storage 存储配置
     */
    private void moveThumbnailBack(FileDO file, StorageDO storage) {
        if (StrUtil.isBlank(file.getThumbnailName())) {
            return;
        }
        String targetPath = normalizeStoragePath(file.getThumbnailPath());
        String sourcePath = normalizeStoragePath(storage.getRecycleBinPath() + targetPath);
        try {
            if (fileStorageService.exists(storage.getCode(), storage.getBucketName(), sourcePath)) {
                if (this.isReferencedInRecycleBin(storage, file.getThumbnailPath(), file.getId())) {
                    log.warn("回收站缩略图 [{}] 仍被其他回收记录引用，采用复制而非移动", sourcePath);
                    fileStorageService.copy(storage.getCode(), storage.getBucketName(), storage
                        .getBucketName(), sourcePath, targetPath);
                } else {
                    fileStorageService.move(storage.getCode(), storage.getBucketName(), storage
                        .getBucketName(), sourcePath, targetPath);
                }
            }
        } catch (Exception e) {
            log.warn("缩略图 [{}] 移回原目录失败", sourcePath, e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        FileDO file = this.getById(id);
        StorageDO storage = null;
        if (!FileTypeEnum.DIR.equals(file.getType())) {
            storage = storageService.getById(file.getStorageId());
            AdminMessages.check(storage == null, STORAGE_NOT_FOUND, file.getStorageId());
        }
        // 删除记录，条件更新未命中时说明已被并发还原或删除
        int affected = fileMapper.deleteRecycledByIds(List.of(id), UserContextHolder
            .getUserId(), LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        AdminMessages.check(affected != 1, FILE_NOT_FOUND, id);
        if (FileTypeEnum.DIR.equals(file.getType())) {
            return;
        }
        storage = Objects.requireNonNull(storage);
        // 删除文件
        String sourcePath = normalizeStoragePath(
            storage.getRecycleBinPath() + normalizeStoragePath(file.getPath()));
        // 回收站中的主文件可能仍被其他回收记录用作缩略图路径，保留供其还原/删除
        if (this.isReferencedInRecycleBin(storage, file.getPath(), file.getId())) {
            log.warn("回收站主文件 [{}] 仍被其他回收记录引用，跳过删除", sourcePath);
        } else {
            fileStorageService.delete(storage.getCode(), storage.getBucketName(), sourcePath);
        }
        // 缩略图随主文件一并删除（附属文件，失败仅告警，不阻断主文件删除）；
        // 缩略图路径可能同时是其他回收记录的主文件路径（同批删除时只移动一次），
        // 仍被引用时跳过删除，避免其他记录无法还原
        if (StrUtil.isNotBlank(file.getThumbnailName())) {
            String thumbnailPath = normalizeStoragePath(storage.getRecycleBinPath()
                + normalizeStoragePath(file.getThumbnailPath()));
            if (this.isReferencedInRecycleBin(storage, file.getThumbnailPath(), file.getId())) {
                log.warn("回收站缩略图 [{}] 仍被其他回收记录引用，跳过删除", thumbnailPath);
            } else {
                try {
                    fileStorageService
                        .delete(storage.getCode(), storage.getBucketName(), thumbnailPath);
                } catch (Exception e) {
                    log.warn("缩略图 [{}] 删除失败", thumbnailPath, e);
                }
            }
        }
        // 补偿清理遗留在原目录的缩略图（历史数据未随迁或移动失败被捕获的场景）
        this.cleanupOriginalThumbnail(file, storage);
    }

    /**
     * 检查库内路径是否仍被其他回收站记录引用
     *
     * <p>
     * 同存储下，同一物理路径可能被多条回收记录共享：A 的缩略图路径恰好等于 B 的主文件
     * 路径时，批量删除只移动一次物理文件，两条记录共享回收站中的同一文件。此时对任一
     * 记录的单独还原或永久删除都不能直接移动/删除该文件，需保留副本供另一条记录。
     * </p>
     *
     * @param storage 存储配置
     * @param dbPath  库内路径（主文件路径或缩略图路径）
     * @param selfId  当前记录 ID（排除自身引用）
     * @return 是否仍被其他回收站记录引用
     */
    private boolean isReferencedInRecycleBin(StorageDO storage, String dbPath, Long selfId) {
        String name = FileNameUtil.getName(dbPath);
        String parentPath = StrUtil.blankToDefault(
            StrUtil.removeSuffix(dbPath, StringConstants.SLASH + name), StringConstants.SLASH);
        Long tenantId =
            TenantContextHolder.isIgnore() ? null : TenantContextHolder.getTenantId();
        return fileMapper.countRecycleBinReferences(storage.getId(), dbPath, parentPath, name,
            selfId, tenantId) > 0;
    }

    /**
     * 补偿清理遗留在原目录的缩略图
     *
     * <p>
     * 历史回收记录的缩略图可能未随主文件移入回收站（含移动失败被捕获的场景），主文件
     * 清除时一并补偿清理。原目录路径是其他有效记录的主文件路径，或缩略图仍被同存储
     * 其他有效记录引用时跳过，防止误删恰与缩略图同名的有效主文件（回收记录自身已逻辑
     * 删除，不会命中）。删除本身幂等（本地 deleteIfExists / 对象存储 deleteObject），
     * 无需探测存在性；补偿为尽力而为，失败仅记录告警。
     * </p>
     *
     * @param file    文件
     * @param storage 存储配置
     */
    private void cleanupOriginalThumbnail(FileDO file, StorageDO storage) {
        if (StrUtil.isBlank(file.getThumbnailName())) {
            return;
        }
        String dbOriginalPath = file.getThumbnailPath();
        String originalPath = normalizeStoragePath(dbOriginalPath);
        try {
            boolean referenced = fileMapper.lambdaQuery()
                .eq(FileDO::getStorageId, storage.getId())
                .and(wrapper -> wrapper.eq(FileDO::getPath, dbOriginalPath)
                    .or(nested -> nested.eq(FileDO::getParentPath, file.getParentPath())
                        .eq(FileDO::getThumbnailName, file.getThumbnailName())))
                .exists();
            if (referenced) {
                return;
            }
            fileStorageService.delete(storage.getCode(), storage.getBucketName(), originalPath);
        } catch (Exception e) {
            log.warn("原目录缩略图 [{}] 补偿清理失败", originalPath, e);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clean() {
        // 查询回收站记录
        List<FileDO> files = fileMapper.selectListInRecycleBin();
        if (CollUtil.isEmpty(files)) {
            return;
        }
        // 批量获取存储配置，缺失时在更新记录和物理删除前拒绝
        Map<Long, List<FileDO>> filesByStorageId =
            files.stream().collect(Collectors.groupingBy(FileDO::getStorageId));
        List<StorageDO> storages = storageService.listByIds(filesByStorageId.keySet());
        Map<Long, StorageDO> storageById = storages.stream()
            .collect(Collectors.toMap(StorageDO::getId, Function.identity(),
                (existing, replacement) -> existing));
        for (Map.Entry<Long, List<FileDO>> entry : filesByStorageId.entrySet()) {
            AdminMessages.check(storageById.get(entry.getKey()) == null, STORAGE_NOT_FOUND,
                entry.getKey());
        }
        // 按所选记录 ID 条件更新并校验受影响行数，任何记录状态变化时整批回滚
        LocalDateTime updateTime = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        Long userId = UserContextHolder.getUserId();
        List<Long> fileIds = files.stream().map(FileDO::getId).toList();
        int totalAffected = 0;
        for (List<Long> batch : CollUtil.split(fileIds, STORAGE_PATH_QUERY_BATCH_SIZE)) {
            totalAffected += fileMapper.cleanRecycleBinByIds(batch, userId, updateTime);
        }
        AdminMessages.check(totalAffected != fileIds.size(), FILE_NOT_FOUND,
            fileIds.get(0));
        // 删除文件
        for (Map.Entry<Long, List<FileDO>> entry : filesByStorageId.entrySet()) {
            StorageDO storage = storageById.get(entry.getKey());
            Set<String> deletePaths = this.buildStorageDeletePaths(storage, entry.getValue());
            if (CollUtil.isNotEmpty(deletePaths)) {
                this.deleteStorageFiles(storage, deletePaths);
            }
        }
    }

    /**
     * 收集清空回收站时需要删除的存储路径，包含缩略图与原目录候选。
     *
     * @param storage 存储配置
     * @param storageFiles 存储文件列表
     * @return 待删除存储路径集合
     */
    private Set<String> buildStorageDeletePaths(StorageDO storage, List<FileDO> storageFiles) {
        // 遗留原目录缩略图候选（库内形态 → 物理形态）
        Map<String, String> originalThCandidates = new HashMap<>();
        Set<String> thumbnailNames = new HashSet<>();
        for (FileDO file : storageFiles) {
            String thumbnailDbPath = file.getThumbnailPath();
            if (thumbnailDbPath == null) {
                continue;
            }
            originalThCandidates.put(thumbnailDbPath, normalizeStoragePath(thumbnailDbPath));
            thumbnailNames.add(file.getThumbnailName());
        }
        // 批量预查有效引用，构建跳过集合（防误删有效主文件/仍被引用的缩略图）
        Set<String> skipPaths = this.buildThumbnailSkipPaths(storage, originalThCandidates
            .keySet(), thumbnailNames);
        // 回收站目录主文件与缩略图 + 未被引用的遗留原目录缩略图，合并单次批量删除；
        // 使用 LinkedHashSet 去重，避免缩略图路径与其他记录主路径重合时重复删除
        Set<String> deletePaths = new LinkedHashSet<>();
        storageFiles
            .forEach(file -> deletePaths.addAll(this.buildRecycleFilePaths(storage, file)));
        originalThCandidates.forEach((dbPath, physicalPath) -> {
            if (!skipPaths.contains(dbPath)) {
                deletePaths.add(physicalPath);
            }
        });
        return deletePaths;
    }

    /**
     * 按批删除存储侧文件，避免单次请求路径过多。
     *
     * @param storage 存储配置
     * @param deletePaths 待删除的存储路径集合
     */
    private void deleteStorageFiles(StorageDO storage, Set<String> deletePaths) {
        // 回收站清空可能涉及大量文件，按批提交删除，避免单次请求路径过多
        List<String> paths = new ArrayList<>(deletePaths);
        for (int i = 0; i < paths.size(); i += STORAGE_PATH_QUERY_BATCH_SIZE) {
            int end = Math.min(i + STORAGE_PATH_QUERY_BATCH_SIZE, paths.size());
            fileStorageService.batchDelete(storage.getCode(), storage.getBucketName(),
                paths.subList(i, end));
        }
    }

    /**
     * 规范化存储路径分隔符与前缀斜杠。
     *
     * @param path 存储路径
     * @return 规范化后的路径
     */
    private String normalizeStoragePath(String path) {
        return StoragePathUtils.normalize(path);
    }

    /**
     * 批量预查遗留原目录缩略图的有效引用，构建跳过集合
     *
     * <p>
     * 同存储下候选路径被其他有效记录用作主文件路径，或被其他有效记录用作缩略图路径时，
     * 对应库内路径加入跳过集合，防止补偿清理误删有效文件。主文件路径查询走
     * {@code idx_file_path}；缩略图路径先按名称缩小，再在内存中校验精确路径，避免
     * {@code parent_path × thumbnail_name} 的笛卡尔积语义误保护。清空回收站时候选可能
     * 很多，查询按批拼接 IN 条件，避免超出数据库占位符上限。
     * </p>
     *
     * @param storage        存储配置
     * @param candidatePaths 遗留原目录缩略图候选（库内路径）
     * @param thumbnailNames 候选缩略图名称集合
     * @return 跳过集合（库内路径形态）
     */
    private Set<String> buildThumbnailSkipPaths(StorageDO storage, Set<String> candidatePaths,
        Set<String> thumbnailNames) {
        if (CollUtil.isEmpty(candidatePaths)) {
            return Set.of();
        }
        // 候选路径被其他有效记录用作主文件路径
        List<FileDO> mainPathFiles = new ArrayList<>();
        for (List<String> batch : CollUtil.split(candidatePaths, STORAGE_PATH_QUERY_BATCH_SIZE)) {
            mainPathFiles.addAll(fileMapper.lambdaQuery()
                .eq(FileDO::getStorageId, storage.getId())
                .in(FileDO::getPath, batch)
                .list());
        }
        // 候选路径被其他有效记录用作缩略图路径
        List<FileDO> thumbnailFiles = new ArrayList<>();
        if (CollUtil.isNotEmpty(thumbnailNames)) {
            for (List<String> batch : CollUtil.split(thumbnailNames,
                STORAGE_PATH_QUERY_BATCH_SIZE)) {
                thumbnailFiles.addAll(fileMapper.lambdaQuery()
                    .eq(FileDO::getStorageId, storage.getId())
                    .in(FileDO::getThumbnailName, batch)
                    .list());
            }
        }
        return resolveSkipPaths(candidatePaths, mainPathFiles, thumbnailFiles);
    }

    /**
     * 从有效记录中计算需要跳过的候选路径
     *
     * @param candidatePaths 候选路径
     * @param mainPathFiles  主文件路径命中的有效记录
     * @param thumbnailFiles 缩略图名称命中的有效记录
     * @return 跳过集合
     */
    static Set<String> resolveSkipPaths(Set<String> candidatePaths, List<FileDO> mainPathFiles,
        List<FileDO> thumbnailFiles) {
        Set<String> skipPaths = new HashSet<>();
        mainPathFiles.forEach(fileRecord -> skipPaths.add(fileRecord.getPath()));
        thumbnailFiles.forEach(fileRecord -> {
            String thumbnailPath = fileRecord.getThumbnailPath();
            if (thumbnailPath != null && candidatePaths.contains(thumbnailPath)) {
                skipPaths.add(thumbnailPath);
            }
        });
        return skipPaths;
    }

    /**
     * 构建回收站中文件待删除的物理路径列表（主文件 + 缩略图）
     *
     * @param storage 存储配置
     * @param file    文件
     * @return 物理路径列表
     */
    private List<String> buildRecycleFilePaths(StorageDO storage, FileDO file) {
        List<String> paths = new ArrayList<>();
        paths.add(normalizeStoragePath(storage.getRecycleBinPath() + normalizeStoragePath(file
            .getPath())));
        if (file.getThumbnailPath() != null) {
            paths.add(normalizeStoragePath(storage.getRecycleBinPath()
                + normalizeStoragePath(file.getThumbnailPath())));
        }
        return paths;
    }

    /**
     * 根据 ID 查询
     *
     * @param id ID
     * @return 文件信息
     */
    private FileDO getById(Long id) {
        FileDO file = fileMapper.selectByIdInRecycleBin(id);
        if (file == null) {
            throw AdminMessages.business(FILE_NOT_FOUND, id);
        }
        return file;
    }
}

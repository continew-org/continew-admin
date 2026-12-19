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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.config.file.FileRecorderImpl;
import top.continew.admin.system.constant.MultipartUploadConstants;
import top.continew.admin.system.enums.FileTypeEnum;
import top.continew.admin.system.enums.FileUploadProgressStatusEnum;
import top.continew.admin.system.mapper.FileMapper;
import top.continew.admin.system.mapper.StorageMapper;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.query.FileQuery;
import top.continew.admin.system.model.resp.file.FileResp;
import top.continew.admin.system.model.resp.file.FileStatisticsResp;
import top.continew.admin.system.model.resp.file.FileUploadProgressResp;
import top.continew.admin.system.service.FileRecycleService;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.util.UploadOwnershipUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;
import top.continew.starter.storage.core.FileStorageService;
import top.continew.starter.storage.domain.model.resp.FilePartInfo;
import top.continew.starter.storage.domain.model.resp.MultipartInitResp;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 文件管理、回收站与上传会话数据边界集成测试（L2）
 *
 * <p>
 * 验证文件记录的租户隔离（含原始 SQL 与 XML 条件更新）、批量删除全或无与目录非空回滚、
 * 回收站恢复/删除/清空的租户边界和副作用顺序、上传进度与分片会话的 owner 归属。
 * 探针数据按唯一前缀直插并经 JdbcTemplate 物理清理，Redis 键仅使用测试唯一前缀。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class FileDataBoundaryIntegrationTest extends BaseIntegrationTest {

    private static final long DEFAULT_STORAGE_ID = 1L;
    private static final long TENANT_A = 880001L;
    private static final long TENANT_B = 880002L;
    private static final long USER_A = 11L;
    private static final long USER_B = 12L;

    @Autowired
    private FileMapper fileMapper;

    @Autowired
    private FileService fileService;

    @Autowired
    private FileRecycleService fileRecycleService;

    @Autowired
    private FileRecorderImpl fileRecorder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private String probePrefix;

    private SaTokenContext originalSaTokenContext;

    private final List<String> redisKeys = new ArrayList<>();

    @BeforeEach
    void setUp() {
        probePrefix = "it_fdb_" + System.nanoTime();
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        TenantContextHolder.clear();
        UserContextHolder.clearContext();
    }

    @AfterEach
    void cleanUp() {
        StpUtil.logout();
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        TenantContextHolder.clear();
        jdbcTemplate.update("DELETE FROM sys_file WHERE name LIKE ? ESCAPE '!'",
            likePrefix(probePrefix));
        jdbcTemplate.update("DELETE FROM sys_storage WHERE code LIKE ? ESCAPE '!'",
            likePrefix(probePrefix));
        List<String> keys = new ArrayList<>(redisKeys);
        keys.addAll(stringRedisTemplate.keys("file:upload:progress:" + TENANT_A + ":" + USER_A
            + ":" + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("file:upload:progress:" + TENANT_A + ":" + USER_B
            + ":" + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("file:upload:progress:" + TENANT_B + ":" + USER_A
            + ":" + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("multipart:*:" + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("multipart:*:" + TENANT_A + ":" + USER_A + ":"
            + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("multipart:*:" + TENANT_A + ":" + USER_B + ":"
            + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("multipart:*:" + TENANT_B + ":" + USER_A + ":"
            + probePrefix + "*"));
        keys.addAll(stringRedisTemplate.keys("multipart:*:" + probePrefix));
        if (!keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
        redisKeys.clear();
    }

    private String likePrefix(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    }

    @Test
    @SuppressWarnings("java:S5961")
    void rawQueriesShouldApplyTenantConditionIncludingSubqueries() {
        long activeA = insertFile(TENANT_A, "a_" + UUID_SUFFIX, 11L, FileTypeEnum.IMAGE, 1L, 0L,
            null, "/raw", "/raw/a.txt", null);
        long activeB = insertFile(TENANT_B, "b_" + UUID_SUFFIX, 23L, FileTypeEnum.IMAGE, 1L, 0L,
            null, "/raw", "/raw/b.txt", null);
        long recycledA = insertFile(TENANT_A, "ra_" + UUID_SUFFIX, 1L, FileTypeEnum.DIR, 1L, 1L,
            null, "/raw", "/raw/ra", null);
        long recycledB = insertFile(TENANT_B, "rb_" + UUID_SUFFIX, 1L, FileTypeEnum.DIR, 1L, 1L,
            null, "/raw", "/raw/rb", null);
        long sharedA = insertFile(TENANT_A, "sa_" + UUID_SUFFIX, 1L, FileTypeEnum.IMAGE, 1L, 1L,
            null, "/raw", "/raw/shared.txt", null);
        long sharedB = insertFile(TENANT_B, "sb_" + UUID_SUFFIX, 1L, FileTypeEnum.IMAGE, 1L, 1L,
            null, "/raw", "/raw/shared.txt", null);
        long deleteNoRecycleB = insertFile(TENANT_B, "dc_" + UUID_SUFFIX, 1L, FileTypeEnum.IMAGE,
            1L, 0L, null, "/raw", "/raw/dc.txt", null);
        long deleteRecycledB = insertFile(TENANT_B, "dr_" + UUID_SUFFIX, 1L, FileTypeEnum.DIR,
            1L, 1L, null, "/raw", "/raw/dr", null);

        TenantUtils.execute(TENANT_A, () -> {
            List<FileStatisticsResp> statistics = fileMapper.statistics();
            assertThat(statistics)
                .allSatisfy(item -> assertThat(item.getNumber()).isEqualTo(1L));
            assertThat(statistics.stream().mapToLong(FileStatisticsResp::getSize).sum())
                .as("统计只能汇总当前租户")
                .isEqualTo(11L);

            List<FileDO> recycledRows = fileMapper.selectListInRecycleBin();
            assertThat(recycledRows).extracting(FileDO::getId).contains(recycledA, sharedA)
                .doesNotContain(recycledB, sharedB);
            assertThat(fileMapper.selectByIdInRecycleBin(recycledB)).isNull();
            assertThat(fileMapper.selectByIdInRecycleBin(recycledA)).isNotNull();
            Page<FileDO> page = fileMapper.selectPageInRecycleBin(new Page<>(1, 100),
                new LambdaQueryWrapper<FileDO>().eq(FileDO::getDeleted, 1L));
            assertThat(page.getRecords()).extracting(FileDO::getId).contains(recycledA, sharedA)
                .doesNotContain(recycledB, sharedB);
            assertThat(fileMapper.countRecycleBinReferences(DEFAULT_STORAGE_ID, "/raw/shared.txt",
                "/raw", "shared.txt", -1L, TENANT_A)).as("共享引用统计的子查询不能跨租户").isEqualTo(1L);
            TenantUtils.executeIgnore(() -> assertThat(fileMapper.countRecycleBinReferences(
                DEFAULT_STORAGE_ID, "/raw/shared.txt", "/raw", "shared.txt", -1L, null))
                .as("忽略租户时引用计数不得因空租户条件漏计共享记录").isEqualTo(2L));

            assertThat(fileMapper.restoreInRecycleBin(recycledB, 1L, LocalDateTime.now()))
                .as("跨租户恢复更新必须未命中").isZero();
            assertThat(fileMapper.softDeleteActiveByIds(List.of(activeB), 1L, LocalDateTime.now()))
                .as("跨租户批量逻辑删除必须未命中").isZero();
            assertThat(fileMapper.deleteWithoutRecycleBin(List.of(deleteNoRecycleB), 1L,
                LocalDateTime.now())).as("跨租户无回收站删除必须未命中").isZero();
            assertThat(fileMapper.deleteRecycledByIds(List.of(deleteRecycledB), 1L,
                LocalDateTime.now())).as("跨租户回收站彻底删除必须未命中").isZero();
            assertThat(fileMapper.cleanRecycleBinByIds(List.of(recycledB), 1L,
                LocalDateTime.now())).as("跨租户回收站清空必须未命中").isZero();
        });
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, recycledB)).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, activeB)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, deleteNoRecycleB)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, deleteRecycledB)).isEqualTo(1L);

        TenantUtils.execute(TENANT_B, () -> {
            assertThat(fileMapper.restoreInRecycleBin(recycledB, 1L, LocalDateTime.now()))
                .as("同租户恢复更新应命中").isEqualTo(1);
            assertThat(fileMapper.softDeleteActiveByIds(List.of(activeB), 1L,
                LocalDateTime.now())).as("同租户批量逻辑删除应命中").isEqualTo(1);
            assertThat(fileMapper.deleteWithoutRecycleBin(List.of(deleteNoRecycleB), 1L,
                LocalDateTime.now())).as("同租户无回收站删除应命中").isEqualTo(1);
            assertThat(fileMapper.deleteRecycledByIds(List.of(deleteRecycledB), 1L,
                LocalDateTime.now())).as("同租户回收站彻底删除应命中").isEqualTo(1);
            assertThat(fileMapper.cleanRecycleBinByIds(List.of(sharedB), 1L,
                LocalDateTime.now())).as("同租户回收站清空应命中").isEqualTo(1);
        });
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, recycledB)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, activeB)).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, deleteNoRecycleB)).isEqualTo(deleteNoRecycleB);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, deleteRecycledB)).isEqualTo(deleteRecycledB);
        assertThat(jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?",
            Long.class, sharedB)).isEqualTo(sharedB);
        assertThat(activeA).isPositive();
    }

    @Test
    void serviceReadPathsShouldIsolateTenantAndStorage() {
        String sharedHash = "hash_" + System.nanoTime();
        long fileA = insertFile(TENANT_A, "check_a_" + UUID_SUFFIX, 7L, FileTypeEnum.IMAGE, 1L,
            0L, sharedHash, "/check", "/check/a.png", null);
        long fileB = insertFile(TENANT_B, "check_b_" + UUID_SUFFIX, 9L, FileTypeEnum.IMAGE, 1L,
            0L, sharedHash, "/check", "/check/b.png", null);
        long dirA = insertFile(TENANT_A, "dir_a_" + UUID_SUFFIX, null, FileTypeEnum.DIR, 1L, 0L,
            null, "/root", "/root/dir_a", null);
        insertFile(TENANT_A, "child_a_" + UUID_SUFFIX, 5L, FileTypeEnum.DOC, 1L, 0L, null,
            "/root/dir_a", "/root/dir_a/a.txt", null);
        insertFile(TENANT_A, "child_b_" + UUID_SUFFIX, 13L, FileTypeEnum.DOC, 1L, 0L, null,
            "/root/dir_a", "/root/dir_a/b.txt", null);
        insertFile(TENANT_B, "child_cross_" + UUID_SUFFIX, 100L, FileTypeEnum.DOC, 1L, 0L, null,
            "/root/dir_a", "/root/dir_a/cross.txt", null);
        insertFile(TENANT_A, "child_other_storage_" + UUID_SUFFIX, 200L, FileTypeEnum.DOC, 2L,
            0L, null, "/root/dir_a", "/root/dir_a/other-storage.txt", null);
        long dirB = insertFile(TENANT_B, "dir_b_" + UUID_SUFFIX, null, FileTypeEnum.DIR, 1L, 0L,
            null, "/root", "/root/dir_b", null);
        insertFile(TENANT_B, "dir_b_child_" + UUID_SUFFIX, 1L, FileTypeEnum.DIR, 1L, 0L, null,
            "/root/dir_b", "/root/dir_b/sub", null);

        runAs(TENANT_A, USER_A, () -> {
            FileResp check = fileService.check(sharedHash);
            assertThat(check).as("秒传查重只能命中本租户文件").isNotNull();
            assertThat(check.getId()).isEqualTo(fileA);
            assertThat(fileService.calcDirSize(dirA)).as("目录递归大小只汇总本租户同存储子项")
                .isEqualTo(18L);
            assertThatThrownBy(() -> fileService.calcDirSize(dirB))
                .as("跨租户目录大小计算必须拒绝")
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
        });
        runAs(TENANT_B, USER_B, () -> {
            FileResp check = fileService.check(sharedHash);
            assertThat(check).isNotNull();
            assertThat(check.getId()).isEqualTo(fileB);
        });
    }

    @Test
    void batchDeleteShouldRejectWholeBatchAndRollbackOnDirectoryNotEmpty() {
        long dirA = insertFile(TENANT_A, "del_a_" + UUID_SUFFIX, null, FileTypeEnum.DIR, 1L, 0L,
            null, "/del", "/del/a", null);
        long dirB = insertFile(TENANT_B, "del_b_" + UUID_SUFFIX, null, FileTypeEnum.DIR, 1L, 0L,
            null, "/del", "/del/b", null);
        long parent = insertFile(TENANT_A, "del_parent_" + UUID_SUFFIX, null, FileTypeEnum.DIR,
            1L, 0L, null, "/del", "/del/parent", null);
        long child = insertFile(TENANT_A, "del_child_" + UUID_SUFFIX, null, FileTypeEnum.DIR, 1L,
            0L, null, "/del/parent", "/del/parent/child", null);

        runAs(TENANT_A, USER_A, () -> {
            List<Long> nullOnlyIds = Collections.singletonList((Long) null);
            List<Long> mixedNullIds = Arrays.asList(dirA, (Long) null);
            List<Long> crossTenantIds = List.of(dirA, dirB);
            List<Long> parentIds = List.of(parent);
            assertThatThrownBy(() -> fileService.delete(nullOnlyIds))
                .as("仅含空 ID 的批量删除必须整批拒绝")
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
            assertThatThrownBy(() -> fileService.delete(mixedNullIds))
                .as("批量混入空 ID 必须整批拒绝")
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
            assertThatThrownBy(() -> fileService.delete(crossTenantIds))
                .as("批量混入越权对象必须整批拒绝")
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
            assertThatThrownBy(() -> fileService.delete(parentIds))
                .as("目录仍有未选中子项时必须拒绝")
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("不为空");
        });
        assertThat(deletedFlag(dirA)).as("整批拒绝不得逻辑删除本租户对象").isZero();
        assertThat(deletedFlag(dirB)).isZero();
        assertThat(deletedFlag(parent)).as("目录非空拒绝应回滚条件更新").isZero();
        assertThat(deletedFlag(child)).isZero();

        runAs(TENANT_A, USER_A, () -> fileService.delete(List.of(parent, child)));
        assertThat(deletedFlag(parent)).as("批量同时选中目录与子项应成功").isEqualTo(1L);
        assertThat(deletedFlag(child)).isEqualTo(1L);
        assertThat(deletedFlag(dirB)).isZero();
    }

    @Test
    void deleteWithoutRecycleBinShouldZeroOutRecordAndRejectMissingStorage() {
        String storageCode = probePrefix + "_n";
        jdbcTemplate.update("INSERT INTO sys_storage (name, code, type, bucket_name, domain, "
            + "multipart_upload_threshold, multipart_upload_part_size, multipart_temp_dir, "
            + "recycle_bin_enabled, recycle_bin_path, is_default, sort, status, create_user, "
            + "create_time, deleted) VALUES (?, ?, 1, ?, ?, NULL, NULL, NULL, b'0', NULL, b'0', "
            + "999, 1, 1, NOW(), 0)", storageCode, storageCode, "/tmp/" + probePrefix + "/",
            "http://localhost:8000/file/");
        Long storageId = jdbcTemplate.queryForObject(
            "SELECT id FROM sys_storage WHERE code = ?", Long.class, storageCode);
        long dir = insertFile(TENANT_A, "norecycle_dir_" + UUID_SUFFIX, null, FileTypeEnum.DIR,
            storageId, 0L, null, "/nr", "/nr/dir", null);
        long missingStorageDir = insertFile(TENANT_A, "missing_storage_" + UUID_SUFFIX, null,
            FileTypeEnum.DIR, 987654321L, 0L, null, "/nr", "/nr/missing", null);

        runAs(TENANT_A, USER_A, () -> {
            List<Long> missingStorageIds = List.of(missingStorageDir);
            assertThatThrownBy(() -> fileService.delete(missingStorageIds))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("存储");
            fileService.delete(List.of(dir));
        });
        assertThat(deletedFlag(missingStorageDir)).as("存储配置缺失时不得更新记录").isZero();
        assertThat(deletedFlag(dir)).as("无回收站删除应将 deleted 置为 id").isEqualTo(dir);
    }

    @Test
    void recycleBinServiceShouldIsolateTenantAndSideEffects() {
        long recycledA = insertFile(TENANT_A, probePrefix + "_recycle_a", null, FileTypeEnum.DIR,
            1L, 1L, null, "/recycle", "/recycle/a", null);
        long recycledB = insertFile(TENANT_B, probePrefix + "_recycle_b", null, FileTypeEnum.DIR,
            1L, 1L, null, "/recycle", "/recycle/b", null);
        long activeA = insertFile(TENANT_A, probePrefix + "_active_a", null, FileTypeEnum.DIR, 1L,
            0L, null, "/recycle", "/recycle/active", null);

        runAs(TENANT_A, USER_A, () -> {
            FileQuery query = new FileQuery();
            query.setOriginalName(probePrefix);
            PageResp<FileResp> page = fileRecycleService.page(query, new PageQuery(1, 100));
            assertThat(page.getList()).extracting(FileResp::getId).contains(recycledA)
                .doesNotContain(recycledB, activeA);
            assertThatThrownBy(() -> fileRecycleService.restore(recycledB))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
            assertThatThrownBy(() -> fileRecycleService.delete(recycledB))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已不存在");
        });
        assertThat(deletedFlag(recycledB)).as("跨租户回收站操作不得改变记录").isEqualTo(1L);
        assertThat(deletedFlag(recycledA)).isEqualTo(1L);

        runAs(TENANT_A, USER_A, () -> fileRecycleService.clean());
        assertThat(deletedFlag(recycledA)).as("清空只处理当前租户回收站记录")
            .isEqualTo(recycledA);
        assertThat(deletedFlag(recycledB)).as("跨租户回收站记录必须保留").isEqualTo(1L);

        runAs(TENANT_B, USER_B, () -> {
            fileRecycleService.restore(recycledB);
        });
        assertThat(deletedFlag(recycledB)).as("同租户还原应生效").isZero();
    }

    @Test
    void uploadProgressShouldBeScopedByOwnerAndMissingOwnerRejectsUpload() {
        String taskId = probePrefix + "_task";
        String progressKey = "file:upload:progress:" + TENANT_A + ":" + USER_A + ":" + taskId;
        redisKeys.add(progressKey);
        String json = "{\"uploadTaskId\":\"" + taskId
            + "\",\"status\":\"UPLOADING\",\"percentage\":50,\"bytesRead\":5,\"totalBytes\":10}";
        RedisUtils.set(progressKey, json, Duration.ofHours(1));

        runAs(TENANT_A, USER_A, () -> {
            FileUploadProgressResp progress = fileService.getUploadProgress(taskId);
            assertThat(progress.getStatus()).isEqualTo(FileUploadProgressStatusEnum.UPLOADING);
            assertThat(progress.getPercentage()).isEqualTo(50);
            FileUploadProgressResp trimmed =
                fileService.getUploadProgress("  " + taskId + "  ");
            assertThat(trimmed.getStatus())
                .isEqualTo(FileUploadProgressStatusEnum.UPLOADING);
            assertThat(trimmed.getUploadTaskId()).isEqualTo(taskId);
        });
        runAs(TENANT_A, USER_B, () -> {
            FileUploadProgressResp progress = fileService.getUploadProgress(taskId);
            assertThat(progress.getStatus()).isEqualTo(FileUploadProgressStatusEnum.NOT_FOUND);
            assertThat(progress.getBytesRead()).isZero();
            assertThat(progress.getTotalBytes()).isZero();
        });
        runAs(TENANT_B, USER_A, () -> {
            FileUploadProgressResp progress = fileService.getUploadProgress(taskId);
            assertThat(progress.getStatus()).isEqualTo(FileUploadProgressStatusEnum.NOT_FOUND);
        });

        UserContextHolder.clearContext();
        TenantContextHolder.clear();
        StpUtil.logout();
        assertThat(fileService.getUploadProgress(taskId).getStatus())
            .isEqualTo(FileUploadProgressStatusEnum.NOT_FOUND);
        assertThatThrownBy(() -> fileService.getUploadProgress(" "))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("上传任务 ID 不能为空");

        Long totalBefore = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_file", Long.class);
        MockMultipartFile file = new MockMultipartFile("file", "no-owner.txt", "text/plain",
            "hello".getBytes());
        assertThatThrownBy(() -> fileService.upload(file, "/", null, taskId))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("用户上下文缺失");
        Long totalAfter = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_file", Long.class);
        assertThat(totalAfter).as("缺少归属上下文时上传不得写入文件记录").isEqualTo(totalBefore);
        Object storedProgress = RedisUtils.get(progressKey);
        assertThat(storedProgress).as("缺少归属上下文时上传不得改动上传进度").isEqualTo(json);
    }

    @Test
    void multipartRecorderShouldBindOwnerAndFailClosedForOtherOwners() {
        String uploadId = probePrefix + "_upload";
        String md5 = probePrefix + "_md5";
        String ownerAMappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + TENANT_A
            + ":" + USER_A + ":" + md5;
        redisKeys.add(ownerAMappingKey);
        MultipartInitResp session = new MultipartInitResp();
        session.setUploadId(uploadId);
        session.setFileId("file-" + uploadId);
        session.setPlatform("local_dev");
        session.setBucket("C:/continew-admin/data/file/");
        session.setFileName("stored.txt");
        session.setOriginalFileName("original.txt");
        session.setFileMd5(md5);
        session.setFileSize(10L);
        session.setParentPath("/");
        session.setPath("stored.txt");
        session.setPartSize(5L);
        session.setContentType("text/plain");

        runAs(TENANT_A, USER_A, () -> {
            fileRecorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));
            Object owner = RedisUtils.get(MultipartUploadConstants.MULTIPART_OWNER_PREFIX
                + uploadId);
            assertThat(owner).isEqualTo(TENANT_A + ":" + USER_A);
            MultipartInitResp loaded = fileRecorder.getMultipartSession(uploadId);
            assertThat(loaded).isNotNull();
            assertThat(loaded.getOriginalFileName()).isEqualTo("original.txt");
            FilePartInfo part = new FilePartInfo();
            part.setUploadId(uploadId);
            part.setPartNumber(1);
            part.setPartSize(5L);
            fileRecorder.saveFilePart(part);
            assertThat(fileRecorder.getFileParts(uploadId)).hasSize(1);

            fileRecorder.setMd5Mapping(md5, uploadId);
            assertThat(fileRecorder.getUploadIdByMd5(md5)).isEqualTo(uploadId);
        });
        runAs(TENANT_A, USER_B, () -> {
            assertThat(fileRecorder.getMultipartSession(uploadId)).isNull();
            assertThat(fileRecorder.getFileParts(uploadId)).isEmpty();
            FilePartInfo invalidPart = part(uploadId);
            assertThatThrownBy(() -> fileRecorder.saveFilePart(invalidPart))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("无效的 uploadId");
            Map<String, String> otherMetadata = Map.of("k", "other");
            assertThatThrownBy(() -> fileRecorder.saveMultipartSession(uploadId, session,
                otherMetadata)).isInstanceOf(BadRequestException.class)
                .hasMessageContaining("无效的 uploadId");
            fileRecorder.deleteMultipartSession(uploadId);
            fileRecorder.deleteFileParts(uploadId);
            assertThat(fileRecorder.getUploadIdByMd5(md5))
                .as("同租户其他用户不得读取他人的复用映射")
                .isNull();
            fileRecorder.deleteMd5Mapping(md5);
            assertThat(stringRedisTemplate.hasKey(ownerAMappingKey)).as("非所有者不得删除本人复用映射")
                .isTrue();
        });
        runAs(TENANT_B, USER_A, () -> {
            assertThat(fileRecorder.getMultipartSession(uploadId)).isNull();
            assertThat(fileRecorder.getUploadIdByMd5(md5)).isNull();
        });
        runAs(TENANT_A, USER_A, () -> {
            assertThat(fileRecorder.getMultipartSession(uploadId)).as("他所有者操作不得覆盖会话")
                .isNotNull();
            assertThat(fileRecorder.getFileParts(uploadId)).hasSize(1);
            Object metadataValue =
                RedisUtils.hGet(MultipartUploadConstants.MULTIPART_METADATA_PREFIX
                    + uploadId, "k");
            assertThat(metadataValue).isEqualTo("v");
            assertThat(fileRecorder.getUploadIdByMd5(md5)).isEqualTo(uploadId);

            fileRecorder.deleteMultipartSession(uploadId);
            assertThat(fileRecorder.getMultipartSession(uploadId)).isNull();
            assertThat(stringRedisTemplate.hasKey(
                MultipartUploadConstants.MULTIPART_OWNER_PREFIX + uploadId)).isFalse();
            fileRecorder.deleteMd5Mapping(md5);
            assertThat(fileRecorder.getUploadIdByMd5(md5)).isNull();
        });

        String legacyUploadId = probePrefix + "_legacy";
        String legacyKey = MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + legacyUploadId;
        redisKeys.add(legacyKey);
        RedisUtils.set(legacyKey, "{\"uploadId\":\"" + legacyUploadId + "\"}", Duration
            .ofHours(24));
        runAs(TENANT_A, USER_A, () -> {
            assertThat(fileRecorder.getMultipartSession(legacyUploadId))
                .as("无 owner 绑定的历史会话必须失败关闭").isNull();
            fileRecorder.deleteMultipartSession(legacyUploadId);
            Object legacySession = RedisUtils.get(legacyKey);
            assertThat(legacySession).as("无归属会话不得被删除").isNotNull();
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"expected", "other", "missing"})
    void multipartMappingCleanupShouldOnlyDeleteExpectedUploadId(String mappingState) {
        String sessionKey = probePrefix + "_conditional_mapping";
        String uploadId = probePrefix + "_expected_upload";
        String otherUploadId = probePrefix + "_other_upload";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + TENANT_A + ":"
            + USER_A + ":" + sessionKey;
        redisKeys.add(mappingKey);
        runAs(TENANT_A, USER_A, () -> {
            if (!"missing".equals(mappingState)) {
                RedisUtils.hSet(mappingKey, "uploadId",
                    "expected".equals(mappingState) ? uploadId : otherUploadId);
                RedisUtils.expire(mappingKey, Duration.ofHours(24));
            }

            boolean removed = fileRecorder.deleteSessionKeyMapping(sessionKey, uploadId);

            assertThat(removed).isEqualTo("expected".equals(mappingState));
            if ("other".equals(mappingState)) {
                assertThat(fileRecorder.getUploadIdBySessionKey(sessionKey))
                    .isEqualTo(otherUploadId);
            } else {
                assertThat(stringRedisTemplate.hasKey(mappingKey)).isFalse();
            }
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void multipartRollbackShouldPreserveNewerSessionMapping(boolean expireFails) {
        String uploadId = probePrefix + "_rollback_upload";
        String otherUploadId = probePrefix + "_successful_upload";
        String sessionKey = probePrefix + "_rollback_mapping";
        String fileMd5 = probePrefix + "_file_md5";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + TENANT_A + ":"
            + USER_A + ":" + sessionKey;
        redisKeys.add(mappingKey);
        FileStorageService storage = mock(FileStorageService.class);
        FileRecorderImpl recorder = new FileRecorderImpl(fileMapper, mock(StorageMapper.class),
            storage);
        runAs(TENANT_A, USER_A, () -> {
            MultipartInitResp session = new MultipartInitResp();
            session.setUploadId(uploadId);
            session.setPlatform("local");
            session.setBucket("bucket");
            session.setPath(uploadId + ".txt");
            session.setFileMd5(fileMd5);
            recorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));
            MultipartInitResp otherSession = new MultipartInitResp();
            otherSession.setUploadId(otherUploadId);
            otherSession.setPlatform("local");
            otherSession.setBucket("bucket");
            otherSession.setPath(otherUploadId + ".txt");
            otherSession.setFileMd5(fileMd5);
            fileRecorder.saveMultipartSession(otherUploadId, otherSession, Map.of("k", "v"));
            fileRecorder.setSessionKeyMapping(sessionKey, otherUploadId);
            IllegalStateException failure = new IllegalStateException("mapping down");
            try (MockedStatic<RedisUtils> redis = mockStatic(RedisUtils.class,
                CALLS_REAL_METHODS)) {
                if (expireFails) {
                    redis.when(() -> RedisUtils.expire(mappingKey, Duration.ofHours(24)))
                        .thenAnswer(invocation -> {
                            RedisUtils.hSet(mappingKey, "uploadId", otherUploadId);
                            throw failure;
                        });
                } else {
                    redis.when(() -> RedisUtils.hSet(mappingKey, "uploadId", uploadId))
                        .thenThrow(failure);
                }
                RedisUtils.hSet(mappingKey, "uploadId", otherUploadId);

                assertThatThrownBy(() -> recorder.setSessionKeyMapping(sessionKey, uploadId))
                    .isInstanceOf(RuntimeException.class)
                    .hasCause(failure);
            }

            assertThat(fileRecorder.getUploadIdBySessionKey(sessionKey)).isEqualTo(otherUploadId);
            assertThat(fileRecorder.getMultipartSession(otherUploadId)).isNotNull();
            assertThat(RedisUtils.<String>hGet(MultipartUploadConstants.MULTIPART_METADATA_PREFIX
                + otherUploadId, "k")).isEqualTo("v");
            assertThat(stringRedisTemplate.hasKey(MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX
                + uploadId)).isFalse();
            assertThat(stringRedisTemplate.hasKey(MultipartUploadConstants.MULTIPART_OWNER_PREFIX
                + uploadId)).isFalse();
            assertThat(stringRedisTemplate.hasKey(MultipartUploadConstants.MULTIPART_METADATA_PREFIX
                + uploadId)).isFalse();
            verify(storage).abortMultipartUpload("local", "bucket", uploadId + ".txt", uploadId);
        });
    }

    @Test
    void multipartExistingOwnerWriteFailureShouldRollbackSessionAndPreserveOwner() {
        String uploadId = probePrefix + "_existing_owner_upload";
        String sessionKey = MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId;
        String metadataKey = MultipartUploadConstants.MULTIPART_METADATA_PREFIX + uploadId;
        String ownerKey = MultipartUploadConstants.MULTIPART_OWNER_PREFIX + uploadId;
        redisKeys.add(sessionKey);
        redisKeys.add(metadataKey);
        redisKeys.add(ownerKey);
        FileStorageService storage = mock(FileStorageService.class);
        StorageMapper storageMapper = mock(StorageMapper.class);
        FileRecorderImpl recorder = new FileRecorderImpl(fileMapper, storageMapper, storage);
        runAs(TENANT_A, USER_A, () -> {
            assertThat(UploadOwnershipUtils.createMultipartOwnerIfAbsent(uploadId)).isTrue();
            MultipartInitResp session = new MultipartInitResp();
            session.setUploadId(uploadId);
            session.setPlatform("local");
            session.setBucket("bucket");
            session.setPath(uploadId + ".txt");
            Map<String, String> metadata = Map.of("k", "v");
            IllegalStateException failure = new IllegalStateException("session down");
            try (MockedStatic<RedisUtils> redis = mockStatic(RedisUtils.class,
                CALLS_REAL_METHODS)) {
                redis.when(() -> RedisUtils.set(eq(sessionKey), any(), any(Duration.class)))
                    .thenThrow(failure);

                assertThatThrownBy(() -> recorder.saveMultipartSession(uploadId, session,
                    metadata)).isInstanceOf(RuntimeException.class).hasCause(failure);
            }

            verify(storage).abortMultipartUpload("local", "bucket", uploadId + ".txt", uploadId);
            Object owner = RedisUtils.get(ownerKey);
            assertThat(owner).isEqualTo(TENANT_A + ":" + USER_A);
            assertThat(stringRedisTemplate.hasKey(sessionKey)).isFalse();
            assertThat(stringRedisTemplate.hasKey(metadataKey)).isFalse();
        });
    }

    @Test
    void multipartMappingFailureWithoutPendingShouldPreserveExistingOwnerAndSession() {
        String uploadId = probePrefix + "_no_pending_upload";
        String sessionKey = probePrefix + "_no_pending_mapping";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + TENANT_A + ":"
            + USER_A + ":" + sessionKey;
        redisKeys.add(mappingKey);
        FileStorageService storage = mock(FileStorageService.class);
        FileRecorderImpl recorder = new FileRecorderImpl(fileMapper, mock(StorageMapper.class),
            storage);
        runAs(TENANT_A, USER_A, () -> {
            MultipartInitResp session = new MultipartInitResp();
            session.setUploadId(uploadId);
            session.setPlatform("local");
            session.setBucket("bucket");
            session.setPath(uploadId + ".txt");
            session.setFileMd5(sessionKey);
            recorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));
            recorder.setSessionKeyMapping(sessionKey, uploadId);
            assertThat(recorder.getUploadIdBySessionKey(sessionKey)).isEqualTo(uploadId);
            IllegalStateException failure = new IllegalStateException("mapping down");
            try (MockedStatic<RedisUtils> redis = mockStatic(RedisUtils.class,
                CALLS_REAL_METHODS)) {
                redis.when(() -> RedisUtils.hSet(eq(mappingKey), eq("uploadId"), eq(uploadId)))
                    .thenThrow(failure);

                assertThatThrownBy(() -> recorder.setSessionKeyMapping(sessionKey, uploadId))
                    .isInstanceOf(RuntimeException.class)
                    .hasCause(failure);
            }

            verify(storage, never()).abortMultipartUpload(any(), any(), any(), any());
            Object owner = RedisUtils.get(MultipartUploadConstants.MULTIPART_OWNER_PREFIX
                + uploadId);
            assertThat(owner).isEqualTo(TENANT_A + ":" + USER_A);
            assertThat(recorder.getMultipartSession(uploadId)).isNotNull();
            assertThat(recorder.getUploadIdBySessionKey(sessionKey)).isEqualTo(uploadId);
            assertThat(stringRedisTemplate.hasKey(MultipartUploadConstants.MULTIPART_METADATA_PREFIX
                + uploadId)).isTrue();
        });
    }

    private static final String UUID_SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);

    private FilePartInfo part(String uploadId) {
        FilePartInfo part = new FilePartInfo();
        part.setUploadId(uploadId);
        part.setPartNumber(2);
        return part;
    }

    private long insertFile(long tenantId, String name, Long size, FileTypeEnum type,
        long storageId, long deleted,
        String sha256, String parentPath, String path, String thumbnailName) {
        String rowName = name.startsWith(probePrefix) ? name : probePrefix + name;
        String originalName = rowName;
        jdbcTemplate.update("INSERT INTO sys_file (name, original_name, size, parent_path, path, "
            + "type, sha256, thumbnail_name, storage_id, create_user, create_time, deleted, "
            + "tenant_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 1, NOW(), ?, ?)", rowName,
            originalName, size, parentPath, path, type.getValue(), sha256, thumbnailName,
            storageId, deleted, tenantId);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_file WHERE name = ?", Long.class,
            rowName);
    }

    private Long deletedFlag(long id) {
        return jdbcTemplate.queryForObject("SELECT deleted FROM sys_file WHERE id = ?", Long.class,
            id);
    }

    private void runAs(long tenantId, long userId, Runnable action) {
        StpUtil.login(userId);
        UserContext context = new UserContext();
        context.setId(userId);
        context.setTenantId(tenantId);
        UserContextHolder.setContext(context, false);
        try {
            TenantUtils.execute(tenantId, action);
        } finally {
            UserContextHolder.clearContext();
            StpUtil.logout();
        }
    }
}

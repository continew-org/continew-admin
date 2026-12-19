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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.redisson.api.RLock;
import org.redisson.api.RMap;
import org.redisson.api.RedissonClient;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.system.constant.MultipartUploadConstants;
import top.continew.admin.system.mapper.FileMapper;
import top.continew.admin.system.mapper.StorageMapper;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.model.resp.file.MultipartUploadCreateResp;
import top.continew.admin.system.util.UploadOwnershipUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.storage.core.FileStorageService;
import top.continew.starter.storage.domain.model.resp.FileInfo;
import top.continew.starter.storage.domain.model.resp.MultipartInitResp;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 文件记录展示名测试
 *
 * <p>
 * 分片上传的落盘文件名是唯一 ID，原始文件名由 starter 会话携带并在完成时回填到 {@link FileInfo}。这里固定三条契约：
 * 新增与更新都使用回填后的原始名；原始名为空时新增保留存储名、更新沿用已有展示名；会话 JSON 往返不丢原始名。
 * </p>
 *
 * @author luoqiz
 * @since 5.0.0
 */
class FileRecorderImplTest {

    private static final String STORED_NAME = "3f2a1c9e5b7d4a6f8c0e1d2b3a4c5d6e.pdf";

    private static final String ORIGINAL_NAME = "年度报告.pdf";

    private FileMapper fileMapper;

    private FileStorageService fileStorageService;

    private FileRecorderImpl fileRecorder;

    private RedissonClient redissonClient;

    private RLock ownerLock;

    private MockedStatic<SpringUtil> springUtilMock;

    private MockedStatic<RedisUtils> redisUtilsMock;

    @BeforeEach
    void setUp() throws InterruptedException {
        this.fileMapper = mock(FileMapper.class);
        StorageMapper storageMapper = mock(StorageMapper.class);
        StorageDO storage = new StorageDO();
        storage.setId(1L);
        storage.setCode("local");
        this.stubStorageQuery(storageMapper, storage);
        this.fileStorageService = mock(FileStorageService.class);
        this.fileRecorder =
            new FileRecorderImpl(this.fileMapper, storageMapper, this.fileStorageService);
        // RedisUtils 静态块经 SpringUtil 取 RedissonClient，先桩 SpringUtil 再模拟 RedisUtils
        this.springUtilMock = mockStatic(SpringUtil.class);
        this.redissonClient = mock(RedissonClient.class);
        this.ownerLock = mock(RLock.class);
        when(this.ownerLock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(this.redissonClient.getLock(anyString())).thenReturn(this.ownerLock);
        this.springUtilMock.when(() -> SpringUtil.getBean(RedissonClient.class))
            .thenReturn(this.redissonClient);
        this.redisUtilsMock = mockStatic(RedisUtils.class);
        this.redisUtilsMock.when(RedisUtils::getClient).thenReturn(this.redissonClient);
        this.redisUtilsMock.when(() -> RedisUtils.<String>get(anyString())).thenReturn("0:1");
    }

    @AfterEach
    void tearDown() {
        this.redisUtilsMock.close();
        this.springUtilMock.close();
    }

    @Test
    void shouldUseOriginalNameWhenInserting() {
        this.stubFileQuery(null);
        ArgumentCaptor<FileDO> captor = ArgumentCaptor.forClass(FileDO.class);
        when(this.fileMapper.insert(captor.capture())).thenReturn(1);

        assertTrue(this.fileRecorder.update(this.buildFileInfo(ORIGINAL_NAME)));

        assertEquals(ORIGINAL_NAME, captor.getValue().getOriginalName());
        assertEquals(STORED_NAME, captor.getValue().getName());
    }

    @Test
    void shouldUseOriginalNameWhenUpdatingExistingRecord() {
        FileDO existFile = new FileDO();
        existFile.setId(9L);
        this.stubFileQuery(existFile);
        ArgumentCaptor<FileDO> captor = ArgumentCaptor.forClass(FileDO.class);
        when(this.fileMapper.updateById(captor.capture())).thenReturn(1);

        assertTrue(this.fileRecorder.update(this.buildFileInfo(ORIGINAL_NAME)));

        assertEquals(9L, captor.getValue().getId());
        assertEquals(ORIGINAL_NAME, captor.getValue().getOriginalName());
    }

    @Test
    void shouldKeepStoredNameWhenOriginalNameMissingOnInsert() {
        this.stubFileQuery(null);
        ArgumentCaptor<FileDO> captor = ArgumentCaptor.forClass(FileDO.class);
        when(this.fileMapper.insert(captor.capture())).thenReturn(1);

        assertTrue(this.fileRecorder.update(this.buildFileInfo(null)));

        assertEquals(STORED_NAME, captor.getValue().getOriginalName());
    }

    @Test
    void shouldKeepExistingOriginalNameWhenOriginalNameMissingOnUpdate() {
        FileDO existFile = new FileDO();
        existFile.setId(9L);
        existFile.setOriginalName(ORIGINAL_NAME);
        this.stubFileQuery(existFile);
        ArgumentCaptor<FileDO> captor = ArgumentCaptor.forClass(FileDO.class);
        when(this.fileMapper.updateById(captor.capture())).thenReturn(1);

        assertTrue(this.fileRecorder.update(this.buildFileInfo(null)));

        assertEquals(ORIGINAL_NAME, captor.getValue().getOriginalName());
    }

    @Test
    void shouldPreserveOriginalNameAcrossSessionJsonRoundTrip() {
        MultipartInitResp session = new MultipartInitResp();
        session.setUploadId("upload-1");
        session.setFileName(STORED_NAME);
        session.setOriginalFileName(ORIGINAL_NAME);
        session.setFileSize(1024L);

        MultipartUploadCreateResp stored = FileRecorderImpl.toCreateResp(session);
        MultipartUploadCreateResp restored = JSONUtil.toBean(JSONUtil.toJsonStr(stored),
            MultipartUploadCreateResp.class);
        MultipartInitResp actual = FileRecorderImpl.toInitResp(restored);

        assertEquals(ORIGINAL_NAME, actual.getOriginalFileName());
        assertEquals(STORED_NAME, actual.getFileName());
    }

    @Test
    void shouldRollbackKeysAndAbortStorageWhenSessionWriteFails() {
        String uploadId = "upload-rollback-session";
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.set(anyString(), any(), any(Duration.class)))
                .thenThrow(new IllegalStateException("redis down"));

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldRollbackKeysAndAbortStorageWhenMetadataWriteFails() {
        String uploadId = "upload-rollback-metadata";
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(anyString(), anyString(), any()))
                .thenThrow(new IllegalStateException("redis down"));

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldRollbackKeysAndAbortStorageWhenOwnerBindFails() {
        String uploadId = "upload-rollback-owner";
        IllegalStateException failure = new IllegalStateException("redis down");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenThrow(failure);

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertSame(failure, exception.getCause());
            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldRollbackSessionAndPreserveOwnerWhenExistingOwnerWriteFails() {
        String uploadId = "upload-existing-owner";
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(uploadId);
        IllegalStateException failure = new IllegalStateException("session down");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(false);
            this.redisUtilsMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
            this.redisUtilsMock.when(() -> RedisUtils.set(anyString(), any(), any(Duration.class)))
                .thenThrow(failure);
            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertSame(failure, exception.getCause());
            verify(this.fileStorageService).abortMultipartUpload("local", "bucket", "2026/10/21/"
                + STORED_NAME, uploadId);
            this.redisUtilsMock.verify(() -> RedisUtils.delete(
                MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId));
            this.redisUtilsMock.verify(() -> RedisUtils.delete(
                MultipartUploadConstants.MULTIPART_METADATA_PREFIX + uploadId));
            this.redisUtilsMock.verify(() -> RedisUtils.delete(ownerKey), never());
        }
    }

    @Test
    void shouldPropagateOwnerLockBusyWithoutRollback() throws InterruptedException {
        String uploadId = "upload-owner-lock-busy";
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            when(this.ownerLock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(false);

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            BusinessException exception = assertThrows(BusinessException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertTrue(exception.getMessage().contains("请稍后重试"));
            this.redisUtilsMock.verify(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class)), never());
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
            verify(this.fileStorageService, never()).abortMultipartUpload(any(), any(), any(),
                any());
        }
    }

    @Test
    void shouldKeepSessionWhenOwnerLockReleaseFailsAfterBind() {
        String uploadId = "upload-owner-unlock-fail";
        String sessionKey = MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX + uploadId;
        String metadataKey = MultipartUploadConstants.MULTIPART_METADATA_PREFIX + uploadId;
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            doThrow(new IllegalMonitorStateException("lock lost")).when(this.ownerLock).unlock();

            MultipartInitResp session = buildSession(uploadId);
            this.fileRecorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));

            this.redisUtilsMock.verify(
                () -> RedisUtils.set(eq(sessionKey), any(), any(Duration.class)));
            this.redisUtilsMock.verify(() -> RedisUtils.hSet(eq(metadataKey), eq("k"), eq("v")));
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
            verify(this.ownerLock).unlock();
            verify(this.fileStorageService, never()).abortMultipartUpload(any(), any(), any(),
                any());
        }
    }

    @Test
    void shouldSkipMappingRollbackWhenPendingMissing() {
        String uploadId = "upload-no-pending-owned";
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(uploadId);
        IllegalStateException failure = new IllegalStateException("redis down");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(anyString(), anyString(), any()))
                .thenThrow(failure);

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.setMd5Mapping("md5-no-pending", uploadId));

            assertSame(failure, exception.getCause());
            this.redisUtilsMock.verify(() -> RedisUtils.get(ownerKey), never());
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
            verify(this.fileStorageService, never()).abortMultipartUpload(any(), any(), any(),
                any());
        }
    }

    @Test
    void shouldRollbackSessionAndAbortStorageWhenSessionKeyMappingFails() {
        String uploadId = "upload-rollback-mapping";
        String md5 = "md5-rollback";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + "0:1:" + md5;
        IllegalStateException failure = new IllegalStateException("redis down");
        RMap<String, String> mapping = this.stubUploadIdMapping(mappingKey);
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(eq(mappingKey), eq("uploadId"), any()))
                .thenThrow(failure);
            MultipartInitResp session = buildSession(uploadId);
            session.setFileMd5(md5);
            this.fileRecorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.setSessionKeyMapping(md5, uploadId));

            assertSame(failure, exception.getCause());
            this.verifyRollback(uploadId, this.redisUtilsMock);
            verify(mapping).remove("uploadId", uploadId);
            this.redisUtilsMock.verify(() -> RedisUtils.delete(mappingKey), never());
        }
    }

    @Test
    void shouldRollbackSessionAndAbortStorageWhenSessionKeyMappingExpireFails() {
        String uploadId = "upload-rollback-mapping-expire";
        String md5 = "md5-rollback-expire";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + "0:1:" + md5;
        IllegalStateException failure = new IllegalStateException("expire down");
        RMap<String, String> mapping = this.stubUploadIdMapping(mappingKey);
        Map<String, String> mappingState = new HashMap<>(Map.of("uploadId", uploadId));
        when(mapping.remove("uploadId", uploadId))
            .thenAnswer(invocation -> mappingState.remove("uploadId", uploadId));
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.expire(eq(mappingKey), any(Duration.class)))
                .thenThrow(failure);
            MultipartInitResp session = buildSession(uploadId);
            session.setFileMd5(md5);
            this.fileRecorder.saveMultipartSession(uploadId, session, Map.of());

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.setSessionKeyMapping(md5, uploadId));

            assertSame(failure, exception.getCause());
            this.verifyRollback(uploadId, this.redisUtilsMock);
            verify(mapping).remove("uploadId", uploadId);
            assertTrue(mappingState.isEmpty());
            this.redisUtilsMock.verify(() -> RedisUtils.delete(mappingKey), never());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldPreserveOtherSessionMappingWhenInitializationFails(boolean expireFails) {
        String uploadId = "upload-rollback-concurrent";
        String otherUploadId = "upload-concurrent-success";
        String sessionKey = "concurrent-session-key";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + "0:1:"
            + sessionKey;
        IllegalStateException failure = new IllegalStateException("mapping down");
        RMap<String, String> mapping = this.stubUploadIdMapping(mappingKey);
        Map<String, String> mappingState = new HashMap<>(Map.of("uploadId", otherUploadId));
        when(mapping.remove("uploadId", uploadId))
            .thenAnswer(invocation -> mappingState.remove("uploadId", uploadId));
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            if (expireFails) {
                this.redisUtilsMock.when(() -> RedisUtils.hSet(mappingKey, "uploadId", uploadId))
                    .thenAnswer(invocation -> {
                        mappingState.put("uploadId", uploadId);
                        return null;
                    });
                this.redisUtilsMock.when(() -> RedisUtils.expire(eq(mappingKey), any(
                    Duration.class))).thenAnswer(invocation -> {
                        mappingState.put("uploadId", otherUploadId);
                        throw failure;
                    });
            } else {
                this.redisUtilsMock.when(() -> RedisUtils.hSet(mappingKey, "uploadId", uploadId))
                    .thenThrow(failure);
            }
            MultipartInitResp session = buildSession(uploadId);
            session.setFileMd5("file-md5");
            this.fileRecorder.saveMultipartSession(uploadId, session, Map.of("k", "v"));

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.setSessionKeyMapping(sessionKey, uploadId));

            assertSame(failure, exception.getCause());
            assertEquals(otherUploadId, mappingState.get("uploadId"));
            verify(mapping).remove("uploadId", uploadId);
            this.redisUtilsMock.verify(() -> RedisUtils.delete(mappingKey), never());
            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldPreserveOriginalExceptionWhenMappingCleanupFails() {
        String uploadId = "upload-rollback-mapping-cleanup";
        String sessionKey = "mapping-cleanup-session-key";
        String mappingKey = MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + "0:1:"
            + sessionKey;
        IllegalStateException writeFailure = new IllegalStateException("mapping down");
        RMap<String, String> mapping = this.stubUploadIdMapping(mappingKey);
        when(mapping.remove("uploadId", uploadId))
            .thenThrow(new IllegalStateException("cleanup down"));
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(mappingKey, "uploadId", uploadId))
                .thenThrow(writeFailure);
            MultipartInitResp session = buildSession(uploadId);
            session.setFileMd5("file-md5");
            this.fileRecorder.saveMultipartSession(uploadId, session, Map.of());

            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.setSessionKeyMapping(sessionKey, uploadId));

            assertSame(writeFailure, exception.getCause());
            verify(mapping).remove("uploadId", uploadId);
            this.redisUtilsMock.verify(() -> RedisUtils.delete(mappingKey), never());
            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldNotDeleteMappingWhenOwnerContextMissing() {
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(null);
            user.when(UserContextHolder::getUserId).thenReturn(1L);

            assertFalse(this.fileRecorder.deleteSessionKeyMapping("session-key", "upload-id"));
            this.redisUtilsMock.verify(RedisUtils::getClient, never());
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
        }
    }

    @Test
    void shouldPreserveRollbackStateWhenAbortFails() {
        String uploadId = "upload-rollback-abort";
        IllegalStateException writeFailure = new IllegalStateException("metadata down");
        IllegalStateException abortFailure = new IllegalStateException("storage down");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(anyString(), anyString(), any()))
                .thenThrow(writeFailure);
            doThrow(abortFailure).when(this.fileStorageService)
                .abortMultipartUpload(any(), any(), any(), any());

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertSame(writeFailure, exception.getCause());
            verify(this.fileStorageService).abortMultipartUpload("local", "bucket", "2026/10/21/"
                + STORED_NAME, uploadId);
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
        }
    }

    @Test
    void shouldPreserveOriginalExceptionWhenRollbackRedisDeleteFails() {
        String uploadId = "upload-rollback-delete";
        IllegalStateException writeFailure = new IllegalStateException("metadata down");
        IllegalStateException deleteFailure = new IllegalStateException("delete down");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(true);
            this.redisUtilsMock.when(() -> RedisUtils.hSet(anyString(), anyString(), any()))
                .thenThrow(writeFailure);
            this.redisUtilsMock.when(() -> RedisUtils.delete(anyString()))
                .thenThrow(deleteFailure);

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            RuntimeException exception = assertThrows(RuntimeException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertSame(writeFailure, exception.getCause());
            this.verifyRollback(uploadId, this.redisUtilsMock);
        }
    }

    @Test
    void shouldNotCleanupOrAbortWhenOwnerRejected() {
        String uploadId = "upload-other-owner";
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(uploadId);
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<UserContextHolder> user = mockStatic(UserContextHolder.class)) {
            tenant.when(TenantContextHolder::getTenantId).thenReturn(0L);
            user.when(UserContextHolder::getUserId).thenReturn(1L);
            this.redisUtilsMock.when(() -> RedisUtils.setIfAbsent(anyString(), any(), any(
                Duration.class))).thenReturn(false);
            this.redisUtilsMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:99");

            MultipartInitResp session = buildSession(uploadId);
            Map<String, String> metadata = Map.of("k", "v");
            BadRequestException exception = assertThrows(BadRequestException.class,
                () -> this.fileRecorder.saveMultipartSession(uploadId, session, metadata));

            assertTrue(exception.getMessage().contains("无效的 uploadId"));
            this.redisUtilsMock.verify(() -> RedisUtils.delete(anyString()), never());
            verify(this.fileStorageService, never()).abortMultipartUpload(any(), any(), any(),
                any());
        }
    }

    @SuppressWarnings("unchecked")
    private RMap<String, String> stubUploadIdMapping(String mappingKey) {
        RMap<String, String> mapping = mock(RMap.class);
        when(this.redissonClient.<String, String>getMap(mappingKey)).thenReturn(mapping);
        return mapping;
    }

    private void verifyRollback(String uploadId, MockedStatic<RedisUtils> redis) {
        redis.verify(() -> RedisUtils.delete(MultipartUploadConstants.MULTIPART_UPLOAD_PREFIX
            + uploadId));
        redis.verify(() -> RedisUtils.delete(MultipartUploadConstants.MULTIPART_METADATA_PREFIX
            + uploadId));
        redis.verify(() -> RedisUtils.delete(UploadOwnershipUtils.buildMultipartOwnerKey(
            uploadId)));
        verify(this.fileStorageService).abortMultipartUpload("local", "bucket", "2026/10/21/"
            + STORED_NAME, uploadId);
    }

    private MultipartInitResp buildSession(String uploadId) {
        MultipartInitResp session = new MultipartInitResp();
        session.setUploadId(uploadId);
        session.setPlatform("local");
        session.setBucket("bucket");
        session.setFileName(STORED_NAME);
        session.setOriginalFileName(ORIGINAL_NAME);
        session.setPath("2026/10/21/" + STORED_NAME);
        session.setFileSize(1024L);
        return session;
    }

    @SuppressWarnings("unchecked")
    private void stubStorageQuery(StorageMapper storageMapper, StorageDO storage) {
        LambdaQueryChainWrapper<StorageDO> query = mock(LambdaQueryChainWrapper.class);
        when(storageMapper.lambdaQuery()).thenReturn(query);
        when(query.eq(any(), any())).thenReturn(query);
        when(query.one()).thenReturn(storage);
    }

    @SuppressWarnings("unchecked")
    private void stubFileQuery(FileDO existFile) {
        LambdaQueryChainWrapper<FileDO> query = mock(LambdaQueryChainWrapper.class);
        when(this.fileMapper.lambdaQuery()).thenReturn(query);
        when(query.eq(any(), any())).thenReturn(query);
        when(query.one()).thenReturn(existFile);
    }

    private FileInfo buildFileInfo(String originalFileName) {
        FileInfo fileInfo = new FileInfo();
        fileInfo.setPlatform("local");
        fileInfo.setBucket("test");
        fileInfo.setName(STORED_NAME);
        fileInfo.setPath("2026/10/21/" + STORED_NAME);
        fileInfo.setOriginalFileName(originalFileName);
        fileInfo.setSize(1024L);
        Map<String, String> metadata = new HashMap<>();
        metadata.put("uploadId", "upload-1");
        metadata.put("sha256", "e3b0c44298fc1c149afbf4c8996fb924");
        fileInfo.setMetadata(metadata);
        return fileInfo;
    }
}

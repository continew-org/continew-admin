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

package top.continew.admin.system.util;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 上传归属工具测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UploadOwnershipUtilsTest {

    private static final String UPLOAD_ID = "upload-1";

    private MockedStatic<TenantContextHolder> tenantMock;

    private MockedStatic<UserContextHolder> userMock;

    private MockedStatic<RedisUtils> redisMock;

    private RLock lock;

    @BeforeEach
    void setUp() throws InterruptedException {
        this.tenantMock = mockStatic(TenantContextHolder.class);
        this.userMock = mockStatic(UserContextHolder.class);
        this.redisMock = mockStatic(RedisUtils.class);
        this.tenantMock.when(TenantContextHolder::getTenantId).thenReturn(0L);
        this.userMock.when(UserContextHolder::getUserId).thenReturn(1L);
        RedissonClient client = mock(RedissonClient.class);
        this.lock = mock(RLock.class);
        when(this.lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(true);
        when(client.getLock(anyString())).thenReturn(this.lock);
        this.redisMock.when(RedisUtils::getClient).thenReturn(client);
    }

    @AfterEach
    void tearDown() {
        this.redisMock.close();
        this.userMock.close();
        this.tenantMock.close();
    }

    @Test
    void shouldRunActionAndUnlockWhenOwned() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
        AtomicBoolean invoked = new AtomicBoolean();

        UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true));

        assertTrue(invoked.get());
        verify(this.lock).unlock();
    }

    @Test
    void shouldRejectAndUnlockWhenOwnerMismatch() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:2");
        AtomicBoolean invoked = new AtomicBoolean();

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true)));

        assertTrue(exception.getMessage().contains("无效的 uploadId"));
        assertFalse(invoked.get());
        verify(this.lock).unlock();
    }

    @Test
    void shouldRejectAndUnlockWhenOwnerMissing() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn(null);
        AtomicBoolean invoked = new AtomicBoolean();

        assertThrows(BadRequestException.class,
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true)));

        assertFalse(invoked.get());
        verify(this.lock).unlock();
    }

    @Test
    void shouldUnlockWhenActionThrows() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
        IllegalStateException failure = new IllegalStateException("storage down");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> {
                throw failure;
            }));

        assertSame(failure, actual);
        verify(this.lock).unlock();
    }

    @Test
    void shouldPreserveActionResultWhenUnlockFails() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
        doThrow(new IllegalMonitorStateException("lock lost")).when(this.lock).unlock();
        AtomicBoolean invoked = new AtomicBoolean();

        assertDoesNotThrow(
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true)));

        assertTrue(invoked.get());
    }

    @Test
    void shouldPreserveActionFailureWhenUnlockFails() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
        doThrow(new IllegalMonitorStateException("lock lost")).when(this.lock).unlock();
        IllegalStateException failure = new IllegalStateException("storage down");

        IllegalStateException actual = assertThrows(IllegalStateException.class,
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> {
                throw failure;
            }));

        assertSame(failure, actual);
    }

    @Test
    void shouldRejectWithoutRunningActionWhenLockWaitTimesOut() throws InterruptedException {
        when(this.lock.tryLock(anyLong(), any(TimeUnit.class))).thenReturn(false);
        AtomicBoolean invoked = new AtomicBoolean();

        BusinessException exception = assertThrows(BusinessException.class,
            () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true)));

        assertTrue(exception.getMessage().contains("请稍后重试"));
        assertFalse(invoked.get());
        verify(this.lock).tryLock(5L, TimeUnit.SECONDS);
        verify(this.lock, never()).unlock();
    }

    @Test
    void shouldRestoreInterruptAndRejectWhenLockWaitInterrupted() throws InterruptedException {
        when(this.lock.tryLock(anyLong(), any(TimeUnit.class)))
            .thenThrow(new InterruptedException("interrupted"));
        AtomicBoolean invoked = new AtomicBoolean();
        try {
            BusinessException exception = assertThrows(BusinessException.class,
                () -> UploadOwnershipUtils.withOwnedUploadId(UPLOAD_ID, () -> invoked.set(true)));

            assertTrue(exception.getMessage().contains("请稍后重试"));
            assertTrue(Thread.currentThread().isInterrupted());
            assertFalse(invoked.get());
            verify(this.lock).tryLock(5L, TimeUnit.SECONDS);
            verify(this.lock, never()).unlock();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void shouldDeleteOwnerOnlyWhenStillOwned() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:2");

        UploadOwnershipUtils.deleteMultipartOwner(UPLOAD_ID);

        this.redisMock.verify(() -> RedisUtils.delete(anyString()), never());
        verify(this.lock).unlock();
    }

    @Test
    void shouldPreserveDeleteResultWhenUnlockFails() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");
        doThrow(new IllegalMonitorStateException("lock lost")).when(this.lock).unlock();

        UploadOwnershipUtils.deleteMultipartOwner(UPLOAD_ID);

        this.redisMock.verify(() -> RedisUtils.delete(ownerKey));
        verify(this.lock).unlock();
    }

    @Test
    void shouldDeleteOwnerWhenStillOwned() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");

        UploadOwnershipUtils.deleteMultipartOwner(UPLOAD_ID);

        this.redisMock.verify(() -> RedisUtils.delete(ownerKey));
        verify(this.lock).unlock();
    }

    @Test
    void shouldKeepExpectedOwnerMessageWhenVerifyPassesOrFails() {
        String ownerKey = UploadOwnershipUtils.buildMultipartOwnerKey(UPLOAD_ID);
        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn("0:1");

        UploadOwnershipUtils.verifyMultipartOwner(UPLOAD_ID);

        this.redisMock.when(() -> RedisUtils.get(ownerKey)).thenReturn(null);
        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> UploadOwnershipUtils.verifyMultipartOwner(UPLOAD_ID));
        assertEquals("无效的 uploadId: " + UPLOAD_ID, exception.getMessage());
    }
}

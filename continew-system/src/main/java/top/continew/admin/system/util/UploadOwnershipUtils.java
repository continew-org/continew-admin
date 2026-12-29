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

import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RLock;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.constant.MultipartUploadConstants;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

/**
 * 上传任务与分片会话归属工具
 *
 * <p>归属由当前租户与当前登录用户共同确定；任一上下文缺失时按无归属处理。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
public final class UploadOwnershipUtils {

    private static final String FILE_UPLOAD_PROGRESS_PREFIX = "file:upload:progress:";
    private static final String MULTIPART_OWNER_LOCK_SUFFIX = ":lock";
    private static final long MULTIPART_OWNER_LOCK_WAIT_SECONDS = 5L;
    private static final String UNLOCK_FAILED_LOG = "释放分片归属锁失败: uploadId={}";

    /**
     * 工具类禁止实例化。
     */
    private UploadOwnershipUtils() {
    }

    /**
     * 获取当前上传归属标识
     *
     * @return 归属标识；无有效租户或用户上下文时返回 null
     */
    public static String currentOwner() {
        Long tenantId = TenantContextHolder.getTenantId();
        Long userId = UserContextHolder.getUserId();
        if (tenantId == null || userId == null) {
            return null;
        }
        return tenantId + ":" + userId;
    }

    /**
     * 获取当前上传归属标识，缺失上下文时拒绝
     *
     * @return 归属标识
     */
    public static String requireOwner() {
        String owner = currentOwner();
        if (owner == null || StrUtil.isBlank(owner)) {
            throw AdminMessages.badRequest("system.dataPermission.contextMissing");
        }
        return owner;
    }

    /**
     * 构造当前归属下的上传进度键
     *
     * @param uploadTaskId 上传任务 ID
     * @return 进度键；无有效归属上下文时返回 null
     */
    public static String buildUploadProgressKey(String uploadTaskId) {
        String owner = currentOwner();
        if (owner == null) {
            return null;
        }
        return FILE_UPLOAD_PROGRESS_PREFIX + owner + ":" + uploadTaskId;
    }

    /**
     * 构造当前归属下的分片会话复用映射键
     *
     * @param md5 MD5 或会话复用键
     * @return 映射键；无有效归属上下文时返回 null
     */
    public static String resolveUploadIdMappingKey(String md5) {
        String owner = currentOwner();
        if (owner == null) {
            return null;
        }
        return MultipartUploadConstants.MD5_TO_UPLOAD_ID_PREFIX + owner + ":" + md5;
    }

    /**
     * 构造当前归属下的分片会话复用映射键，缺失上下文时拒绝
     *
     * @param md5 MD5 或会话复用键
     * @return 映射键
     */
    public static String buildUploadIdMappingKey(String md5) {
        String key = resolveUploadIdMappingKey(md5);
        if (key == null) {
            throw AdminMessages.badRequest("system.dataPermission.contextMissing");
        }
        return key;
    }

    /**
     * 构造分片会话归属键
     *
     * @param uploadId 分片上传 ID
     * @return 归属键
     */
    public static String buildMultipartOwnerKey(String uploadId) {
        return MultipartUploadConstants.MULTIPART_OWNER_PREFIX + uploadId;
    }

    /**
     * 绑定分片会话归属
     *
     * @param uploadId 分片上传 ID
     * @return 本次调用是否新建了归属键
     */
    public static boolean bindMultipartOwner(String uploadId) {
        if (createMultipartOwnerIfAbsent(uploadId)) {
            return true;
        }
        verifyMultipartOwner(uploadId);
        return false;
    }

    /**
     * 仅当归属键不存在时写入当前归属
     *
     * @param uploadId 分片上传 ID
     * @return 本次调用是否新建了归属键
     */
    public static boolean createMultipartOwnerIfAbsent(String uploadId) {
        String owner = requireOwner();
        RLock lock = acquireMultipartOwnerLock(uploadId);
        try {
            return RedisUtils.setIfAbsent(buildMultipartOwnerKey(uploadId), owner, Duration
                .ofHours(MultipartUploadConstants.DEFAULT_EXPIRE_HOURS));
        } finally {
            try {
                lock.unlock();
            } catch (Exception e) {
                log.warn(UNLOCK_FAILED_LOG, uploadId, e);
            }
        }
    }

    /**
     * 校验已有分片会话归属是否为当前用户
     *
     * @param uploadId 分片上传 ID
     */
    public static void verifyMultipartOwner(String uploadId) {
        String owner = requireOwner();
        Object existing = RedisUtils.get(buildMultipartOwnerKey(uploadId));
        String existingOwner = existing == null ? null : existing.toString();
        AdminMessages.reject(!owner.equals(existingOwner), "system.file.invalidUploadId", uploadId);
    }

    /**
     * 在当前归属仍持有分片会话时执行操作，归属校验与操作期间串行化归属变更
     *
     * @param uploadId 分片上传 ID
     * @param action   归属校验通过后执行的操作
     */
    public static void withOwnedUploadId(String uploadId, Runnable action) {
        String owner = requireOwner();
        RLock lock = acquireMultipartOwnerLock(uploadId);
        try {
            Object existing = RedisUtils.get(buildMultipartOwnerKey(uploadId));
            String existingOwner = existing == null ? null : existing.toString();
            AdminMessages.reject(!owner.equals(existingOwner), "system.file.invalidUploadId",
                uploadId);
            action.run();
        } finally {
            try {
                lock.unlock();
            } catch (Exception e) {
                log.warn(UNLOCK_FAILED_LOG, uploadId, e);
            }
        }
    }

    /**
     * 判断分片会话是否归属当前用户
     *
     * @param uploadId 分片上传 ID
     * @return 是否归属当前用户
     */
    public static boolean isOwnedUploadId(String uploadId) {
        if (StrUtil.isBlank(uploadId)) {
            return false;
        }
        String owner = currentOwner();
        if (owner == null) {
            return false;
        }
        try {
            Object existing = RedisUtils.get(buildMultipartOwnerKey(uploadId));
            return existing != null && owner.equals(existing.toString());
        } catch (Exception e) {
            log.warn("校验分片上传归属失败: uploadId={}", uploadId, e);
            return false;
        }
    }

    /**
     * 删除分片会话归属绑定
     *
     * @param uploadId 分片上传 ID
     */
    public static void deleteMultipartOwner(String uploadId) {
        String owner = currentOwner();
        if (owner == null) {
            return;
        }
        RLock lock = acquireMultipartOwnerLock(uploadId);
        try {
            Object existing = RedisUtils.get(buildMultipartOwnerKey(uploadId));
            String existingOwner = existing == null ? null : existing.toString();
            if (owner.equals(existingOwner)) {
                RedisUtils.delete(buildMultipartOwnerKey(uploadId));
            }
        } finally {
            try {
                lock.unlock();
            } catch (Exception e) {
                log.warn(UNLOCK_FAILED_LOG, uploadId, e);
            }
        }
    }

    /**
     * 获取分片上传归属锁，等待超时或中断时抛出业务异常。
     *
     * @param uploadId 上传会话 ID
     * @return 上传归属分布式锁
     */
    private static RLock acquireMultipartOwnerLock(String uploadId) {
        RLock lock = RedisUtils.getClient()
            .getLock(buildMultipartOwnerKey(uploadId) + MULTIPART_OWNER_LOCK_SUFFIX);
        boolean locked;
        try {
            locked = lock.tryLock(MULTIPART_OWNER_LOCK_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            locked = false;
        }
        if (!locked) {
            log.warn("等待分片归属锁超时: uploadId={}", uploadId);
            throw AdminMessages.business("system.file.multipartBusy");
        }
        return lock;
    }
}

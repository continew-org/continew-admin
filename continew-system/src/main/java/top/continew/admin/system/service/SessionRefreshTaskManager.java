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

package top.continew.admin.system.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;
import top.continew.admin.system.mapper.SessionRefreshTaskMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 会话刷新补偿任务管理
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class SessionRefreshTaskManager {

    private static final long BASE_RETRY_DELAY_SECONDS = 30L;
    private static final long MAX_RETRY_DELAY_SECONDS = 300L;
    private static final long CLAIM_LEASE_SECONDS = 300L;

    private final SessionRefreshTaskMapper baseMapper;

    /**
     * 在当前事务中登记待刷新用户
     *
     * @param userIds  用户 ID 集合
     * @param tenantId 租户 ID
     * @return 用户 ID 到本次登记任务 ID 集合的映射
     */
    public Map<Long, List<Long>> schedule(Collection<Long> userIds, Long tenantId) {
        return this.schedule(userIds, tenantId, SessionRefreshTaskTypeEnum.REFRESH);
    }

    /**
     * 为指定用户批量创建会话上下文刷新任务。
     *
     * @param userIds 用户 ID 集合
     * @param tenantId 租户 ID
     * @param taskType 任务类型
     * @return 按用户分组的任务 ID 映射
     */
    private Map<Long, List<Long>> schedule(Collection<Long> userIds,
        Long tenantId,
        SessionRefreshTaskTypeEnum taskType) {
        if (CollUtil.isEmpty(userIds)) {
            return Map.of();
        }
        Long taskTenantId = tenantId == null ? 0L : tenantId;
        LocalDateTime now = now();
        Map<Long, List<Long>> taskIdsByUser = new LinkedHashMap<>();
        userIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .forEach(userId -> {
                SessionRefreshTaskDO task = new SessionRefreshTaskDO();
                task.setTenantId(taskTenantId);
                task.setUserId(userId);
                task.setTaskType(taskType);
                task.setRetryCount(0);
                task.setNextRetryTime(now);
                task.setRevokeRequired(0);
                baseMapper.insert(task);
                taskIdsByUser.computeIfAbsent(userId, key -> new ArrayList<>())
                    .add(task.getId());
            });
        return taskIdsByUser;
    }

    /**
     * 在当前事务中登记待失效会话的用户
     *
     * @param userIds  用户 ID 集合
     * @param tenantId 租户 ID
     * @return 用户 ID 到本次登记任务 ID 集合的映射
     */
    public Map<Long, List<Long>> scheduleInvalidate(Collection<Long> userIds, Long tenantId) {
        return this.schedule(userIds, tenantId, SessionRefreshTaskTypeEnum.INVALIDATE);
    }

    /**
     * 查询待处理任务
     *
     * @param limit 最大返回数量
     * @return 待处理任务列表
     */
    public List<SessionRefreshTaskDO> listPending(int limit) {
        return baseMapper.selectPending(now(), limit);
    }

    /**
     * 原子认领一批到期的待处理任务
     *
     * @param limit 最大认领数量
     * @return 本次认领租约
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ClaimLease claimPending(int limit) {
        LocalDateTime currentTime = now();
        List<SessionRefreshTaskDO> candidates = baseMapper.selectPending(currentTime, limit);
        if (CollUtil.isEmpty(candidates)) {
            return ClaimLease.empty();
        }
        return this.claimInternal(candidates.stream()
            .map(SessionRefreshTaskDO::getId)
            .filter(Objects::nonNull)
            .distinct()
            .toList(), currentTime);
    }

    /**
     * 原子认领指定任务
     *
     * @param taskIds 任务 ID 集合
     * @return 本次认领租约
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public ClaimLease claim(Collection<Long> taskIds) {
        if (CollUtil.isEmpty(taskIds)) {
            return ClaimLease.empty();
        }
        List<Long> distinctIds =
            taskIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctIds.isEmpty()) {
            return ClaimLease.empty();
        }
        return this.claimInternal(distinctIds, now());
    }

    /**
     * 认领待处理的会话刷新任务并返回有效租约。
     *
     * @param taskIds 任务 ID 列表
     * @param currentTime 当前时间
     * @return 任务认领租约
     */
    private ClaimLease claimInternal(List<Long> taskIds, LocalDateTime currentTime) {
        String claimToken = UUID.fastUUID().toString(true);
        LocalDateTime claimUntil = currentTime.plusSeconds(CLAIM_LEASE_SECONDS);
        baseMapper.claimTasks(taskIds, claimToken, claimUntil, currentTime);
        List<SessionRefreshTaskDO> tasks =
            baseMapper.selectClaimed(claimToken, currentTime);
        if (CollUtil.isEmpty(tasks)) {
            return ClaimLease.empty();
        }
        return new ClaimLease(claimToken, List.copyOf(tasks));
    }

    /**
     * 校验任务是否仍由指定令牌持有
     *
     * @param taskId     任务 ID
     * @param claimToken 认领令牌
     * @return 是否仍持有
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public boolean isClaimed(Long taskId, String claimToken) {
        if (taskId == null || StrUtil.isBlank(claimToken)) {
            return false;
        }
        return baseMapper.countClaimed(taskId, claimToken, now()) > 0;
    }

    /**
     * 在踢出等副作用前持久化失效补偿阶段
     *
     * @param tasks      任务列表
     * @param claimToken 认领令牌
     * @return 是否全部标记成功且仍持有租约
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public boolean markCompensationRequired(Collection<SessionRefreshTaskDO> tasks,
        String claimToken) {
        if (CollUtil.isEmpty(tasks) || StrUtil.isBlank(claimToken)) {
            return false;
        }
        List<Long> taskIds = tasks.stream()
            .filter(Objects::nonNull)
            .map(SessionRefreshTaskDO::getId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (taskIds.isEmpty()) {
            return false;
        }
        List<SessionRefreshTaskDO> lockedTasks =
            baseMapper.selectByIdsForUpdate(taskIds);
        LocalDateTime currentTime = now();
        if (lockedTasks == null || lockedTasks.size() != taskIds.size()) {
            return false;
        }
        for (SessionRefreshTaskDO task : lockedTasks) {
            if (task == null || !claimToken.equals(task.getClaimToken())
                || task.getClaimUntil() == null
                || task.getClaimUntil().isBefore(currentTime)
                || Integer.valueOf(1).equals(task.getRevokeRequired())) {
                return false;
            }
        }
        if (baseMapper.markCompensationRequired(taskIds, claimToken, currentTime) != taskIds
            .size()) {
            throw new IllegalStateException("会话刷新任务补偿阶段写入数量不一致");
        }
        return true;
    }

    /**
     * 标记指定任务完成
     *
     * @param taskIds    任务 ID 集合
     * @param claimToken 认领令牌
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void complete(Collection<Long> taskIds, String claimToken) {
        if (CollUtil.isEmpty(taskIds) || StrUtil.isBlank(claimToken)) {
            return;
        }
        List<Long> distinctIds =
            taskIds.stream().filter(Objects::nonNull).distinct().toList();
        if (!distinctIds.isEmpty()) {
            baseMapper.completePending(distinctIds, claimToken);
        }
    }

    /**
     * 记录任务失败并计算下次重试时间
     *
     * @param task           任务
     * @param claimToken     认领令牌
     * @param revokeRequired 是否需要撤销刷新会话
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void recordFailure(SessionRefreshTaskDO task,
        String claimToken,
        boolean revokeRequired) {
        if (task == null || task.getId() == null || StrUtil.isBlank(claimToken)) {
            return;
        }
        int retryCount = task.getRetryCount() == null ? 0 : task.getRetryCount();
        long delaySeconds = Math.min(MAX_RETRY_DELAY_SECONDS,
            BASE_RETRY_DELAY_SECONDS << Math.min(retryCount, 4));
        baseMapper.recordFailure(task.getId(), claimToken, now().plusSeconds(delaySeconds),
            revokeRequired ? 1 : 0);
    }

    /**
     * 获取去除纳秒的当前时间。
     *
     * @return 当前时间
     */
    private static LocalDateTime now() {
        return LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).withNano(0);
    }

    /**
     * 任务认领租约
     *
     * @param token 认领令牌
     * @param tasks 本次认领到的任务
     */
    public record ClaimLease(String token, List<SessionRefreshTaskDO> tasks) {

        /**
         * 创建空的任务认领租约。
         *
         * @return 空租约
         */
        public static ClaimLease empty() {
            return new ClaimLease(null, List.of());
        }

        /**
         * 判断租约是否不包含任何任务。
         *
         * @return 是否为空租约
         */
        public boolean isEmpty() {
            return tasks == null || tasks.isEmpty();
        }

        /**
         * 获取本次认领的全部任务 ID
         *
         * @return 任务 ID 列表
         */
        public List<Long> taskIds() {
            return isEmpty()
                ? List.of()
                : tasks.stream()
                    .map(SessionRefreshTaskDO::getId)
                    .filter(Objects::nonNull)
                    .toList();
        }

        /**
         * 获取指定用户本次认领的任务 ID
         *
         * @param userId 用户 ID
         * @return 任务 ID 列表
         */
        public List<Long> taskIdsForUser(Long userId) {
            return tasksForUser(userId).stream()
                .map(SessionRefreshTaskDO::getId)
                .filter(Objects::nonNull)
                .toList();
        }

        /**
         * 获取指定用户本次认领的任务
         *
         * @param userId 用户 ID
         * @return 任务列表
         */
        public List<SessionRefreshTaskDO> tasksForUser(Long userId) {
            if (isEmpty() || userId == null) {
                return List.of();
            }
            return tasks.stream().filter(task -> userId.equals(task.getUserId())).toList();
        }
    }
}

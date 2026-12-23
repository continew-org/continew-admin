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
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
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
     * 标记指定任务完成
     *
     * @param taskIds 任务 ID 集合
     */
    public void complete(Collection<Long> taskIds) {
        if (CollUtil.isEmpty(taskIds)) {
            return;
        }
        List<Long> distinctIds =
            taskIds.stream().filter(Objects::nonNull).distinct().toList();
        if (!distinctIds.isEmpty()) {
            baseMapper.completePending(distinctIds);
        }
    }

    /**
     * 记录任务失败并计算下次重试时间
     *
     * @param task 任务
     */
    public void recordFailure(SessionRefreshTaskDO task) {
        if (task == null || task.getId() == null) {
            return;
        }
        int retryCount = task.getRetryCount() == null ? 0 : task.getRetryCount();
        long delaySeconds = Math.min(MAX_RETRY_DELAY_SECONDS,
            BASE_RETRY_DELAY_SECONDS << Math.min(retryCount, 4));
        baseMapper.recordFailure(task.getId(), now().plusSeconds(delaySeconds));
    }

    private static LocalDateTime now() {
        return LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID).withNano(0);
    }
}

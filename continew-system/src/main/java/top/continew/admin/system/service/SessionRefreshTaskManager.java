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
import top.continew.admin.system.mapper.SessionRefreshTaskMapper;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;

import java.util.Collection;
import java.util.List;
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

    private final SessionRefreshTaskMapper baseMapper;

    /**
     * 在当前事务中登记待刷新用户
     *
     * @param userIds  用户 ID 集合
     * @param tenantId 租户 ID
     */
    public void schedule(Collection<Long> userIds, Long tenantId) {
        if (CollUtil.isEmpty(userIds)) {
            return;
        }
        Long taskTenantId = tenantId == null ? 0L : tenantId;
        userIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .forEach(userId -> {
                SessionRefreshTaskDO task = new SessionRefreshTaskDO();
                task.setTenantId(taskTenantId);
                task.setUserId(userId);
                task.setRetryCount(0);
                baseMapper.insert(task);
            });
    }

    /**
     * 查询待处理任务
     *
     * @param limit 最大返回数量
     * @return 待处理任务列表
     */
    public List<SessionRefreshTaskDO> listPending(int limit) {
        return baseMapper.selectPending(limit);
    }

    /**
     * 标记用户会话刷新任务完成
     *
     * @param tenantId 租户 ID
     * @param userId   用户 ID
     */
    public void complete(Long tenantId, Long userId) {
        baseMapper.completePending(tenantId == null ? 0L : tenantId, userId);
    }

    /**
     * 记录任务失败
     *
     * @param id 任务 ID
     */
    public void recordFailure(Long id) {
        baseMapper.recordFailure(id);
    }
}

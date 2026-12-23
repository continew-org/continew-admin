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

package top.continew.admin.system.model.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import top.continew.admin.common.base.model.entity.BaseDO;
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;

import java.io.Serial;
import java.time.LocalDateTime;

/**
 * 会话刷新补偿任务实体
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@TableName("sys_session_refresh_task")
public class SessionRefreshTaskDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 租户 ID
     */
    private Long tenantId;

    /**
     * 用户 ID
     */
    private Long userId;

    /**
     * 任务类型
     */
    private SessionRefreshTaskTypeEnum taskType;

    /**
     * 重试次数
     */
    private Integer retryCount;

    /**
     * 下次可重试时间
     */
    private LocalDateTime nextRetryTime;

    /**
     * 认领令牌
     */
    private String claimToken;

    /**
     * 认领租约截止时间
     */
    private LocalDateTime claimUntil;

    /**
     * 失效补偿阶段（0：无需补偿；1：踢出已完成仅需撤销；2：需完整踢出与撤销）
     */
    private Integer revokeRequired;
}

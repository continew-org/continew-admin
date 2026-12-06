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

package top.continew.admin.schedule.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.schedule.enums.JobBlockStrategyEnum;
import top.continew.admin.schedule.enums.JobRouteStrategyEnum;
import top.continew.admin.schedule.enums.JobStatusEnum;
import top.continew.admin.schedule.enums.JobTaskTypeEnum;
import top.continew.admin.schedule.enums.JobTriggerTypeEnum;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;

/**
 * 任务创建或修改请求参数
 *
 * @author KAI
 * @author Charles7c
 * @since 3.2.0
 */
@Data
@Schema(description = "任务创建或修改请求参数")
public class JobReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 任务组
     */
    @Schema(description = "任务组", example = "continew-admin")
    @NotBlank(message = "{validation.job.group.required}")
    private String groupName;

    /**
     * 任务名称
     */
    @Schema(description = "任务名称", example = "定时任务1")
    @NotBlank(message = "{validation.job.name.required}")
    @Length(max = 64, message = "{validation.job.name.maxLength}")
    private String jobName;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "定时任务1的描述")
    private String description;

    /**
     * 触发类型
     */
    @Schema(description = "触发类型", example = "2")
    @NotNull(message = "{validation.job.triggerType.invalid}")
    private JobTriggerTypeEnum triggerType;

    /**
     * 间隔时长
     */
    @Schema(description = "间隔时长", example = "60")
    @NotBlank(message = "{validation.job.interval.required}")
    private String triggerInterval;

    /**
     * 执行器类型
     */
    @Schema(description = "执行器类型", example = "1", defaultValue = "1")
    private Integer executorType = 1;

    /**
     * 任务类型
     */
    @Schema(description = "任务类型", example = "1")
    @NotNull(message = "{validation.job.type.invalid}")
    private JobTaskTypeEnum taskType;

    /**
     * 执行器名称
     */
    @Schema(description = "执行器名称", example = "test")
    @NotBlank(message = "{validation.job.executor.required}")
    private String executorInfo;

    /**
     * 任务参数
     */
    @Schema(description = "任务参数", example = "")
    private String argsStr;

    /**
     * 参数类型
     */
    @Schema(description = "参数类型", example = "1")
    private Integer argsType;

    /**
     * 路由策略
     */
    @Schema(description = "路由策略", example = "4")
    @NotNull(message = "{validation.job.routing.invalid}")
    private JobRouteStrategyEnum routeKey;

    /**
     * 阻塞策略
     */
    @Schema(description = "阻塞策略", example = "1")
    @NotNull(message = "{validation.job.blocking.invalid}")
    private JobBlockStrategyEnum blockStrategy;

    /**
     * 超时时间（单位：秒）
     */
    @Schema(description = "超时时间（单位：秒）", example = "60")
    @NotNull(message = "{validation.job.timeout.required}")
    private Integer executorTimeout;

    /**
     * 最大重试次数
     */
    @Schema(description = "最大重试次数", example = "3")
    @NotNull(message = "{validation.job.maxRetries.required}")
    private Integer maxRetryTimes;

    /**
     * 重试间隔（单位：秒）
     */
    @Schema(description = "重试间隔（单位：秒）", example = "1")
    @NotNull(message = "{validation.job.retryInterval.required}")
    private Integer retryInterval;

    /**
     * 并行数
     */
    @Schema(description = "并行数", example = "1")
    @NotNull(message = "{validation.job.parallelism.required}")
    private Integer parallelNum;

    /**
     * 任务状态
     */
    @Schema(description = "任务状态", example = "0", defaultValue = "0")
    private JobStatusEnum jobStatus = JobStatusEnum.DISABLED;

    /**
     * ID
     */
    @Schema(hidden = true)
    private Long id;
}

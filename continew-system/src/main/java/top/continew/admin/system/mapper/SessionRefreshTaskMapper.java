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

package top.continew.admin.system.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 会话刷新补偿任务 Mapper
 *
 * @author Charles7c
 * @since 5.0.0
 */
public interface SessionRefreshTaskMapper extends BaseMapper<SessionRefreshTaskDO> {

    /**
     * 查询待处理的会话刷新补偿任务
     *
     * @param now   当前时间
     * @param limit 最大返回数量
     * @return 待处理任务列表
     */
    @Select("""
        SELECT id, tenant_id, user_id, task_type, retry_count, next_retry_time, create_user, create_time,
               update_user, update_time, deleted
        FROM sys_session_refresh_task
        WHERE deleted = 0 AND next_retry_time <= #{now}
        ORDER BY next_retry_time, id
        LIMIT #{limit}
        """)
    List<SessionRefreshTaskDO> selectPending(@Param("now") LocalDateTime now,
        @Param("limit") int limit);

    /**
     * 标记指定任务已完成
     *
     * @param taskIds 任务 ID 集合
     * @return 受影响行数
     */
    @Update("""
        <script>
        UPDATE sys_session_refresh_task
        SET deleted = id,
            update_time = CURRENT_TIMESTAMP
        WHERE deleted = 0 AND id IN
        <foreach collection="taskIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    int completePending(@Param("taskIds") Collection<Long> taskIds);

    /**
     * 记录任务重试失败并延后下次重试时间
     *
     * @param id            任务 ID
     * @param nextRetryTime 下次重试时间
     * @return 受影响行数
     */
    @Update("""
        UPDATE sys_session_refresh_task
        SET retry_count = retry_count + 1,
            next_retry_time = #{nextRetryTime},
            update_time = CURRENT_TIMESTAMP
        WHERE id = #{id} AND deleted = 0
        """)
    int recordFailure(@Param("id") Long id,
        @Param("nextRetryTime") LocalDateTime nextRetryTime);
}

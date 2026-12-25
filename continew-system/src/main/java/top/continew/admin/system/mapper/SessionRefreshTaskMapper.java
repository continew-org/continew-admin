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
     * 查询待认领的会话刷新补偿任务
     *
     * @param now   当前时间
     * @param limit 最大返回数量
     * @return 待认领任务列表
     */
    @Select("""
        SELECT id, tenant_id, user_id, task_type, retry_count, next_retry_time, claim_token, claim_until,
               revoke_required, create_user, create_time, update_user, update_time, deleted
        FROM sys_session_refresh_task
        WHERE deleted = 0 AND next_retry_time <= #{now}
          AND (claim_until IS NULL OR claim_until < #{now})
        ORDER BY next_retry_time, id
        LIMIT #{limit}
        """)
    List<SessionRefreshTaskDO> selectPending(@Param("now") LocalDateTime now,
        @Param("limit") int limit);

    /**
     * 原子认领指定任务
     *
     * @param taskIds    任务 ID 集合
     * @param claimToken 认领令牌
     * @param claimUntil 租约截止时间
     * @param now        当前时间
     * @return 受影响行数
     */
    @Update("""
        <script>
        UPDATE sys_session_refresh_task
        SET claim_token = #{claimToken},
            claim_until = #{claimUntil},
            update_time = CURRENT_TIMESTAMP
        WHERE deleted = 0
          AND next_retry_time &lt;= #{now}
          AND (claim_until IS NULL OR claim_until &lt; #{now})
          AND id IN
        <foreach collection="taskIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    int claimTasks(@Param("taskIds") Collection<Long> taskIds,
        @Param("claimToken") String claimToken,
        @Param("claimUntil") LocalDateTime claimUntil,
        @Param("now") LocalDateTime now);

    /**
     * 查询指定令牌认领到的任务
     *
     * @param claimToken 认领令牌
     * @param now        当前时间
     * @return 已认领任务列表
     */
    @Select("""
        SELECT id, tenant_id, user_id, task_type, retry_count, next_retry_time, claim_token, claim_until,
               revoke_required, create_user, create_time, update_user, update_time, deleted
        FROM sys_session_refresh_task
        WHERE deleted = 0 AND claim_token = #{claimToken} AND claim_until >= #{now}
        ORDER BY next_retry_time, id
        """)
    List<SessionRefreshTaskDO> selectClaimed(@Param("claimToken") String claimToken,
        @Param("now") LocalDateTime now);

    /**
     * 统计任务是否仍由指定令牌持有
     *
     * @param taskId     任务 ID
     * @param claimToken 认领令牌
     * @param now        当前时间
     * @return 匹配数量
     */
    @Select("""
        SELECT COUNT(*) FROM sys_session_refresh_task
        WHERE id = #{taskId} AND deleted = 0 AND claim_token = #{claimToken} AND claim_until >= #{now}
        """)
    int countClaimed(@Param("taskId") Long taskId,
        @Param("claimToken") String claimToken,
        @Param("now") LocalDateTime now);

    /**
     * 锁定指定任务行以原子校验补偿阶段
     *
     * @param taskIds 任务 ID 集合
     * @return 已锁定任务列表
     */
    @Select("""
        <script>
        SELECT id, revoke_required, claim_token, claim_until
        FROM sys_session_refresh_task
        WHERE deleted = 0 AND id IN
        <foreach collection="taskIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        FOR UPDATE
        </script>
        """)
    List<SessionRefreshTaskDO> selectByIdsForUpdate(@Param("taskIds") Collection<Long> taskIds);

    /**
     * 在踢出等副作用前持久化失效补偿阶段
     *
     * <p>将任务标记为需要完整失效补偿（踢出并撤销刷新会话），后续恢复时即使在线会话已不存在也
     * 会继续完成撤销。</p>
     *
     * @param taskIds    任务 ID 集合
     * @param claimToken 认领令牌
     * @param now        当前时间
     * @return 受影响行数
     */
    @Update("""
        <script>
        UPDATE sys_session_refresh_task
        SET revoke_required = CASE WHEN revoke_required = 0 THEN 2 ELSE revoke_required END,
            update_time = CURRENT_TIMESTAMP
        WHERE deleted = 0
          AND claim_token = #{claimToken}
          AND claim_until &gt;= #{now}
          AND revoke_required &lt;&gt; 1
          AND id IN
        <foreach collection="taskIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    int markCompensationRequired(@Param("taskIds") Collection<Long> taskIds,
        @Param("claimToken") String claimToken,
        @Param("now") LocalDateTime now);

    /**
     * 标记指定任务已完成
     *
     * @param taskIds    任务 ID 集合
     * @param claimToken 认领令牌
     * @return 受影响行数
     */
    @Update("""
        <script>
        UPDATE sys_session_refresh_task
        SET deleted = id,
            claim_token = NULL,
            claim_until = NULL,
            update_time = CURRENT_TIMESTAMP
        WHERE deleted = 0 AND claim_token = #{claimToken} AND id IN
        <foreach collection="taskIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    int completePending(@Param("taskIds") Collection<Long> taskIds,
        @Param("claimToken") String claimToken);

    /**
     * 记录任务重试失败并延后下次重试时间
     *
     * @param id             任务 ID
     * @param claimToken     认领令牌
     * @param nextRetryTime  下次重试时间
     * @param revokeRequired 是否需要撤销刷新会话（0：否；1：是）
     * @return 受影响行数
     */
    @Update("""
        UPDATE sys_session_refresh_task
        SET retry_count = retry_count + 1,
            next_retry_time = #{nextRetryTime},
            revoke_required = CASE WHEN #{revokeRequired} > 0 THEN 1 ELSE revoke_required END,
            claim_token = NULL,
            claim_until = NULL,
            update_time = CURRENT_TIMESTAMP
        WHERE id = #{id} AND deleted = 0 AND claim_token = #{claimToken}
        """)
    int recordFailure(@Param("id") Long id,
        @Param("claimToken") String claimToken,
        @Param("nextRetryTime") LocalDateTime nextRetryTime,
        @Param("revokeRequired") int revokeRequired);
}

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

import com.baomidou.mybatisplus.annotation.InterceptorIgnore;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import top.continew.admin.system.model.entity.MessageDO;
import top.continew.admin.system.model.query.MessageQuery;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.model.resp.message.MessageResp;
import top.continew.starter.data.mapper.BaseMapper;

import java.util.List;

/**
 * 消息 Mapper
 *
 * @author Bull-BCLS
 * @since 1.3.0
 */
public interface MessageMapper extends BaseMapper<MessageDO> {

    /**
     * 分页查询消息列表
     *
     * @param page  分页参数
     * @param query 查询条件
     * @return 消息列表
     */
    IPage<MessageResp> selectMessagePage(@Param("page") Page<MessageDO> page,
        @Param("query") MessageQuery query);

    /**
     * 查询当前用户可访问且未删除的消息详情
     *
     * @param id     消息 ID
     * @param userId 用户 ID
     * @return 消息详情
     */
    MessageDetailResp selectMessageById(@Param("id") Long id,
        @Param("userId") Long userId);

    /**
     * 创建本轮全部已读候选临时表
     *
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    void createReadCandidateTable();

    /**
     * 将当前用户初始快照中的未读消息 ID 写入候选临时表
     *
     * @param userId   用户 ID
     * @param tenantId 租户 ID
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    void insertReadCandidates(@Param("userId") Long userId, @Param("tenantId") Long tenantId);

    /**
     * 从候选临时表按 ID 游标分批读取候选消息 ID
     *
     * @param lastId 上批最后一个消息 ID
     * @param limit  本批上限
     * @return 候选消息 ID 列表
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    List<Long> selectReadCandidateIds(@Param("lastId") Long lastId,
        @Param("limit") Integer limit);

    /**
     * 删除本轮全部已读候选临时表
     *
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    void dropReadCandidateTable();

    /**
     * 按 ID 升序锁定当前用户的指定未读消息 ID
     *
     * @param userId 用户 ID
     * @param ids    消息 ID 列表
     * @return 锁定且仍为未读的消息 ID 列表
     * @since 5.0.0
     */
    List<Long> selectUnreadIdsByUserIdForUpdate(@Param("userId") Long userId,
        @Param("ids") List<Long> ids);

    /**
     * 按 ID 升序锁定当前用户可访问的消息 ID
     *
     * @param userId 用户 ID
     * @param ids    消息 ID 列表（非空）
     * @return 可访问的消息 ID 列表
     * @since 5.0.0
     */
    List<Long> selectRecipientMessageIdsByIdsForUpdate(@Param("userId") Long userId,
        @Param("ids") List<Long> ids);

    /**
     * 查询未读消息数量
     *
     * @param userId 用户 ID
     * @param type   消息类型
     * @return 未读消息数量
     */
    Long selectUnreadCountByUserIdAndType(@Param("userId") Long userId,
        @Param("type") Integer type);
}

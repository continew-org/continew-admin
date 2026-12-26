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

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.model.query.NoticeQuery;
import top.continew.admin.system.model.resp.dashboard.DashboardNoticeResp;
import top.continew.admin.system.model.resp.notice.NoticeResp;
import top.continew.starter.data.mapper.BaseMapper;

import java.util.List;

/**
 * 公告 Mapper
 *
 * @author Charles7c
 * @since 1.1.0
 */
public interface NoticeMapper extends BaseMapper<NoticeDO> {

    /**
     * 按 ID 锁定公告行
     *
     * @param id ID
     * @return 公告 ID
     * @since 5.0.0
     */
    @Select("SELECT id FROM sys_notice WHERE deleted = 0 AND id = #{id} FOR UPDATE")
    Long selectIdByIdForUpdate(@Param("id") Long id);

    /**
     * 查询公告所属租户 ID
     *
     * @param id ID
     * @return 租户 ID
     * @since 5.0.0
     */
    @Select("SELECT tenant_id FROM sys_notice WHERE id = #{id}")
    Long selectTenantIdById(@Param("id") Long id);

    /**
     * 分页查询公告列表
     *
     * @param page  分页条件
     * @param query 查询条件
     * @return 公告列表
     */
    IPage<NoticeResp> selectNoticePage(@Param("page") Page<NoticeDO> page,
        @Param("query") NoticeQuery query);

    /**
     * 查询未读公告 ID 列表
     *
     * @param noticeMethod 通知方式
     * @param userId       用户 ID
     * @return 未读公告 ID 列表
     */
    List<Long> selectUnreadIdsByUserId(@Param("noticeMethod") Integer noticeMethod,
        @Param("userId") Long userId);

    /**
     * 查询仪表盘公告列表
     *
     * @param userId 用户 ID
     * @return 仪表盘公告列表
     */
    List<DashboardNoticeResp> selectDashboardList(@Param("userId") Long userId);
}

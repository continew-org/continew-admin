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

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import org.apache.ibatis.annotations.Param;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.resp.role.RoleUserResp;
import top.continew.starter.data.mapper.BaseMapper;
import top.continew.starter.extension.datapermission.annotation.DataPermission;

import java.util.List;

/**
 * 用户和角色 Mapper
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface UserRoleMapper extends BaseMapper<UserRoleDO> {

    /**
     * 分页查询列表
     *
     * @param page         分页条件
     * @param queryWrapper 查询条件
     * @return 分页列表信息
     */
    @DataPermission(tableAlias = "t2")
    @DataScopeResource(value = DataResourceConstants.USER, tableAlias = "t2")
    IPage<RoleUserResp> selectUserPage(@Param("page") IPage<UserRoleDO> page,
        @Param(Constants.WRAPPER) QueryWrapper<UserRoleDO> queryWrapper);

    /**
     * 查询角色下的用户 ID
     *
     * @param roleId 角色 ID
     * @return 当前数据范围内的用户 ID 列表
     * @since 5.0.0
     */
    @DataPermission(tableAlias = "t2")
    @DataScopeResource(value = DataResourceConstants.USER, tableAlias = "t2")
    List<Long> selectScopedUserIdByRoleId(@Param("roleId") Long roleId);

}

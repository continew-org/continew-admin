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

import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.query.RoleUserQuery;
import top.continew.admin.system.model.resp.role.RoleUserResp;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户和角色业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface UserRoleService {

    /**
     * 分页查询角色关联用户列表
     *
     * @param query     查询条件
     * @param pageQuery 分页查询条件
     * @return 分页信息
     */
    PageResp<RoleUserResp> pageUser(RoleUserQuery query, PageQuery pageQuery);

    /**
     * 批量分配角色给指定用户
     *
     * @param roleIds 角色 ID 列表
     * @param userId  用户 ID
     * @return 是否成功（true：成功；false：无变更/失败）
     */
    boolean assignRolesToUser(List<Long> roleIds, Long userId);

    /**
     * 批量分配角色给用户
     *
     * @param roleId  角色 ID
     * @param userIds 用户 ID 列表
     * @return 是否成功（true：成功；false：无变更/失败）
     */
    boolean assignRoleToUsers(Long roleId, List<Long> userIds);

    /**
     * 租户初始化专用：为内置管理员用户绑定内置管理员角色，绕过系统内置用户守卫。
     * <p>
     * 仅允许租户初始化流程调用，常规分配请使用 {@link #assignRoleToUsers(Long, List)}。
     * </p>
     *
     * @param roleId  角色 ID
     * @param userIds 用户 ID 列表
     * @return 是否成功
     */
    boolean assignRoleToUsersForInit(Long roleId, List<Long> userIds);

    /**
     * 根据 ID 删除
     *
     * @param ids ID 列表
     */
    void deleteByIds(List<Long> ids);

    /**
     * 根据用户 ID 删除
     *
     * @param userIds 用户 ID 列表
     */
    void deleteByUserIds(List<Long> userIds);

    /**
     * 批量插入
     *
     * @param userRoles 数据集
     */
    void saveBatch(List<UserRoleDO> userRoles);

    /**
     * 根据用户 ID 查询
     *
     * @param userId 用户 ID
     * @return 角色 ID 列表
     */
    List<Long> listRoleIdByUserId(Long userId);

    /**
     * 根据角色 ID 查询
     *
     * @param roleId 角色 ID
     * @return 用户 ID 列表
     */
    List<Long> listUserIdByRoleId(Long roleId);

    /**
     * 批量查询角色关联的去重用户 ID
     *
     * @param roleIds 角色 ID 集合
     * @return 用户 ID 列表
     * @since 5.0.0
     */
    List<Long> listUserIdByRoleIds(Collection<Long> roleIds);

    /**
     * 批量查询用户关联的角色 ID
     *
     * @param userIds 用户 ID 列表
     * @return 以用户 ID 为键的角色 ID 列表（无角色的用户不包含在结果中）
     * @since 5.0.0
     */
    Map<Long, List<Long>> listRoleIdsByUserIds(Collection<Long> userIds);

    /**
     * 根据角色 ID 查询当前用户数据范围内的关联用户 ID
     *
     * @param roleId 角色 ID
     * @return 用户 ID 列表
     * @since 5.0.0
     */
    List<Long> listScopedUserIdByRoleId(Long roleId);

    /**
     * 根据角色 ID 判断是否已被用户关联
     *
     * @param roleIds 角色 ID 列表
     * @return 是否已关联（true：已关联；false：未关联）
     */
    boolean isRoleIdExists(List<Long> roleIds);
}

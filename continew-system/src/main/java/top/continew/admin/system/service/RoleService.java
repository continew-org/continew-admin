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

import top.continew.admin.common.base.service.BaseService;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.query.RoleQuery;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.model.req.RoleReq;
import top.continew.admin.system.model.resp.role.RoleDetailResp;
import top.continew.admin.system.model.resp.role.RoleResp;
import top.continew.starter.data.service.IService;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface RoleService
    extends BaseService<RoleResp, RoleDetailResp, RoleQuery, RoleReq>, IService<RoleDO> {

    /**
     * 修改角色权限
     *
     * @param id  角色 ID
     * @param req 请求参数
     */
    void updatePermission(Long id, RolePermissionUpdateReq req);

    /**
     * 修改角色数据范围
     *
     * @param roleId           角色 ID
     * @param dataScope        数据范围
     * @param deptIds          自定义数据范围的部门 ID 列表
     * @param deptCheckStrictly 部门选择是否父子节点关联
     * @since 5.0.0
     */
    void updateDataScope(Long roleId, DataScopeEnum dataScope, List<Long> deptIds,
        Boolean deptCheckStrictly);

    /**
     * 分配角色给用户
     *
     * @param id      角色 ID
     * @param userIds 用户 ID 列表
     */
    void assignToUsers(Long id, List<Long> userIds);

    /**
     * 校验待分配角色均存在且非内置：内置角色仅允许内部初始化分配
     *
     * @param roleIds 待分配角色 ID 集合
     * @since 5.0.0
     */
    void checkAssignableRoles(Collection<Long> roleIds);

    /**
     * 更新用户上下文
     *
     * @param roleId 角色 ID
     */
    void updateUserContext(Long roleId);

    /**
     * 在当前事务中登记指定用户的会话刷新任务
     *
     * @param userIds 用户 ID 集合
     * @return 用户 ID 到任务 ID 集合的映射
     * @since 5.0.0
     */
    Map<Long, List<Long>> scheduleUserContextRefresh(Collection<Long> userIds);

    /**
     * 在当前事务中登记角色下用户的会话刷新任务
     *
     * @param roleId 角色 ID
     * @return 用户 ID 到任务 ID 集合的映射
     * @since 5.0.0
     */
    Map<Long, List<Long>> scheduleRoleUserContextRefresh(Long roleId);

    /**
     * 在当前事务中批量登记多个角色下用户的会话刷新任务
     *
     * @param roleIds 角色 ID 集合
     * @return 用户 ID 到任务 ID 集合的映射
     * @since 5.0.0
     */
    Map<Long, List<Long>> scheduleRolesUserContextRefresh(Collection<Long> roleIds);

    /**
     * 在事务提交后刷新指定用户的会话上下文
     *
     * @param userIds       用户 ID 集合
     * @param tenantId      租户 ID
     * @param taskIdsByUser 用户对应的待完成任务 ID 集合
     * @since 5.0.0
     */
    void refreshUserContexts(Collection<Long> userIds,
        Long tenantId,
        Map<Long, List<Long>> taskIdsByUser);

    /**
     * 根据用户 ID 查询权限码
     *
     * @param userId 用户 ID
     * @return 权限码集合
     */
    Set<String> listPermissionByUserId(Long userId);

    /**
     * 根据用户 ID 查询角色编码
     *
     * @param userId 用户 ID
     * @return 角色编码集合
     */
    Set<String> listCodeByUserId(Long userId);

    /**
     * 根据用户 ID 查询角色
     *
     * @param userId 用户 ID
     * @return 角色集合
     */
    Set<RoleContext> listByUserId(Long userId);

    /**
     * 根据编码查询 ID
     *
     * @param code 编码
     * @return ID
     */
    Long getIdByCode(String code);

    /**
     * 根据角色名称查询
     *
     * @param roleNames 名称列表
     * @return 角色列表
     */
    List<RoleDO> listByNames(List<String> roleNames);

    /**
     * 根据角色名称查询数量
     *
     * @param roleNames 名称列表
     * @return 角色数量
     */
    int countByNames(List<String> roleNames);
}

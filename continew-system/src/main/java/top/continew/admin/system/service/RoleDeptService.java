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

import java.util.Collection;
import java.util.List;

/**
 * 角色和部门关联业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface RoleDeptService {

    /**
     * 新增
     *
     * @param deptIds 部门 ID 列表
     * @param roleId  角色 ID
     * @return 是否新增成功（true：成功；false：无变更/失败）
     */
    boolean add(List<Long> deptIds, Long roleId);

    /**
     * 根据角色 ID 删除
     *
     * @param roleIds 角色 ID 列表
     */
    void deleteByRoleIds(List<Long> roleIds);

    /**
     * 根据部门 ID 删除
     *
     * @param deptIds 部门 ID 列表
     */
    void deleteByDeptIds(List<Long> deptIds);

    /**
     * 根据角色 ID 查询
     *
     * @param roleId 角色 ID
     * @return 部门 ID 列表
     */
    List<Long> listDeptIdByRoleId(Long roleId);

    /**
     * 根据角色 ID 集合查询
     *
     * @param roleIds 角色 ID 集合
     * @return 部门 ID 列表
     * @since 5.0.0
     */
    List<Long> listDeptIdByRoleIds(Collection<Long> roleIds);

    /**
     * 按角色与部门集合锁定查询关联
     *
     * @param roleIds 角色 ID 集合
     * @param deptIds 部门 ID 集合
     * @return 部门 ID 列表
     * @since 5.0.0
     */
    List<Long> listDeptIdByRoleIdsForUpdate(Collection<Long> roleIds, Collection<Long> deptIds);
}

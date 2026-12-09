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
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.query.DeptQuery;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.starter.data.service.IService;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 部门业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface DeptService
    extends BaseService<DeptResp, DeptResp, DeptQuery, DeptReq>, IService<DeptDO> {

    /**
     * 查询子部门列表
     *
     * @param id ID
     * @return 子部门列表
     */
    List<DeptDO> listChildren(Long id);

    /**
     * 通过名称查询部门
     *
     * @param deptNames 名称列表
     * @return 部门列表
     */
    List<DeptDO> listByNames(List<String> deptNames);

    /**
     * 通过名称查询部门数量
     *
     * @param deptNames 名称列表
     * @return 部门数量
     */
    int countByNames(Set<String> deptNames);

    /**
     * 校验部门是否属于当前用户可管理的组织范围
     *
     * <p>目标部门须存在且属于当前租户，并落在操作人角色数据范围对应的部门集合内。超级管理员不受
     * 部门范围限制；租户管理员仅在指定资源声明豁免时不受限制。数据规则只放宽数据行可见性，不放宽
     * 可管理的目标部门。</p>
     *
     * @param deptIds     部门 ID 集合
     * @param resourceKey 调用目的对应的数据资源标识
     * @since 5.0.0
     */
    void checkManageableDepts(Collection<Long> deptIds, String resourceKey);

    /**
     * 查询当前用户可管理的部门树
     *
     * <p>用于用户创建/迁移与部门新增/移动的目标组织域选择。仅用于补全层级的祖先节点标记为导航节点。</p>
     *
     * @param resourceKey 调用目的对应的数据资源标识
     * @return 可管理的部门树
     * @since 5.0.0
     */
    List<DeptResp> listManageableDeptTree(String resourceKey);

    /**
     * 查询当前租户全部部门树
     *
     * <p>用于角色数据权限配置，不套用操作者的业务数据范围；调用方须自行校验配置权限。</p>
     *
     * @return 部门树
     * @since 5.0.0
     */
    List<DeptResp> listTenantDeptTree();
}

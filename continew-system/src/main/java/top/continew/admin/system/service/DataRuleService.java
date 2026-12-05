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

import top.continew.admin.system.model.entity.data.DataRuleConditionDO;
import top.continew.admin.system.model.entity.data.DataRuleDO;
import top.continew.admin.system.model.req.data.DataRuleReq;
import top.continew.admin.system.model.req.data.RoleDataPermissionReq;
import top.continew.admin.system.model.resp.data.DataRuleResp;
import top.continew.admin.system.model.resp.data.RoleDataPermissionResp;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 数据规则业务接口
 *
 * @author Charles7c
 * @since 5.0.0
 */
public interface DataRuleService {

    /**
     * 查询数据规则列表
     *
     * @param resourceId 资源 ID
     * @return 数据规则列表
     */
    List<DataRuleResp> list(Long resourceId);

    /**
     * 查询数据规则详情
     *
     * @param id ID
     * @return 数据规则详情
     */
    DataRuleResp get(Long id);

    /**
     * 新增数据规则
     *
     * @param req 修改参数
     * @return ID
     */
    Long create(DataRuleReq req);

    /**
     * 修改数据规则
     *
     * @param req 修改参数
     * @param id  ID
     */
    void update(DataRuleReq req, Long id);

    /**
     * 删除数据规则
     *
     * @param ids ID 列表
     */
    void delete(List<Long> ids);

    /**
     * 查询角色数据权限
     *
     * @param roleId 角色 ID
     * @return 角色数据权限
     */
    RoleDataPermissionResp getRolePermission(Long roleId);

    /**
     * 修改角色数据权限
     *
     * @param roleId 角色 ID
     * @param req    修改参数
     */
    void updateRolePermission(Long roleId, RoleDataPermissionReq req);

    /**
     * 查询角色生效的数据规则
     *
     * @param resourceId 资源 ID
     * @param roleIds    角色 ID 列表
     * @return 数据规则列表
     */
    List<DataRuleDO> listActiveRules(Long resourceId, Collection<Long> roleIds);

    /**
     * 查询规则条件映射
     *
     * @param ruleIds 规则 ID 列表
     * @return 规则条件映射
     */
    Map<Long, List<DataRuleConditionDO>> mapConditions(Collection<Long> ruleIds);
}

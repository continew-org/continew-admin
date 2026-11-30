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

import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.starter.data.service.IService;

import java.util.List;
import java.util.Set;

/**
 * 角色和菜单业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface RoleMenuService extends IService<RoleMenuDO> {

    /**
     * 新增
     *
     * @param menuIds 菜单 ID 列表
     * @param roleId  角色 ID
     * @return 关联关系是否已变更（true：已变更，含置空撤销；false：无变更）
     */
    boolean add(List<Long> menuIds, Long roleId);

    /**
     * 根据角色 ID 列表删除
     *
     * @param roleIds 角色 ID 列表
     */
    void deleteByRoleIds(List<Long> roleIds);

    /**
     * 根据菜单 ID 列表查询角色 ID 列表
     *
     * @param menuIds 菜单 ID 列表
     * @return 角色 ID 列表
     * @since 5.0.0
     */
    Set<Long> listRoleIdByMenuIds(List<Long> menuIds);

    /**
     * 根据菜单 ID 列表删除
     *
     * @param menuIds 菜单 ID 列表
     * @since 5.0.0
     */
    void deleteByMenuIds(List<Long> menuIds);

    /**
     * 根据角色 ID 列表查询
     *
     * @param roleIds 角色 ID 列表
     * @return 菜单 ID 列表
     */
    List<Long> listMenuIdByRoleIds(List<Long> roleIds);
}

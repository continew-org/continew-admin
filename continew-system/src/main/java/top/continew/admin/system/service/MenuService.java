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
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.query.MenuQuery;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.starter.data.service.IService;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface MenuService
    extends BaseService<MenuResp, MenuResp, MenuQuery, MenuReq>, IService<MenuDO> {

    /**
     * 根据用户 ID 查询
     *
     * @param userId 用户 ID
     * @return 权限码集合
     */
    Set<String> listPermissionByUserId(Long userId);

    /**
     * 批量查询用户权限码
     *
     * @param userIds 用户 ID 列表
     * @return 以用户 ID 为键的权限码集合
     * @since 5.0.0
     */
    Map<Long, Set<String>> listPermissionsByUserIds(Collection<Long> userIds);

    /**
     * 根据角色 ID 查询
     *
     * @param roleId 角色 ID
     * @return 菜单列表
     */
    List<MenuResp> listByRoleId(Long roleId);

    /**
     * 查询租户排除的菜单 ID 列表
     *
     * @return 租户排除的菜单 ID 列表
     */
    List<Long> listExcludeTenantMenu();

    /**
     * 查询当前租户套餐范围内的菜单 ID 列表（作为菜单/权限上限）
     *
     * <p>平台（默认租户）或未启用租户时不设上限，返回 {@code null}；租户管理员角色缺失时按空套餐处理，
     * 返回空列表，避免数据异常被放大为无上限。</p>
     *
     * @return 当前租户套餐范围内的菜单 ID 列表；平台无上限时返回 {@code null}
     * @since 5.0.0
     */
    List<Long> listCurrentTenantMenuIds();

    /**
     * 批量查询菜单及其全部祖先菜单
     *
     * @param menuIds 菜单 ID 集合
     * @return 包含输入菜单及其祖先的菜单列表
     * @since 5.0.0
     */
    List<MenuDO> listAncestors(Collection<Long> menuIds);
}

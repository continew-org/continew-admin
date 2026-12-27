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
import org.apache.ibatis.annotations.Param;
import top.continew.admin.system.model.dto.UserPermissionDTO;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 菜单 Mapper
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface MenuMapper extends BaseMapper<MenuDO> {

    /**
     * 根据用户 ID 查询权限码
     *
     * @param userId 用户 ID
     * @return 权限码集合
     */
    Set<String> selectPermissionByUserId(@Param("userId") Long userId);

    /**
     * 批量查询用户权限码
     *
     * @param userIds 用户 ID 列表
     * @return 用户权限码列表
     * @since 5.0.0
     */
    List<UserPermissionDTO> selectPermissionsByUserIds(@Param("userIds") Collection<Long> userIds);

    /**
     * 根据角色 ID 查询
     *
     * @param roleId 角色 ID
     * @return 菜单列表
     */
    List<MenuDO> selectListByRoleId(@Param("roleId") Long roleId);

    /**
     * 查询菜单及其上级菜单链
     *
     * @param menuId 菜单 ID
     * @return 按自身到根节点顺序排列的菜单链（仅包含 id 与 parentId）
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    List<MenuDO> selectAncestorsById(@Param("menuId") Long menuId);

    /**
     * 批量查询菜单及其上级菜单链
     *
     * @param menuIds 菜单 ID 集合
     * @return 包含输入菜单及其全部祖先的菜单列表
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    List<MenuDO> selectAncestorsByIds(@Param("menuIds") Collection<Long> menuIds);
}

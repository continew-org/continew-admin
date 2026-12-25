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
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.util.Collection;
import java.util.List;

/**
 * 角色和菜单 Mapper
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface RoleMenuMapper extends BaseMapper<RoleMenuDO> {

    /**
     * 根据角色 ID 列表查询
     *
     * @param roleIds 角色 ID 列表
     * @return 菜单 ID 列表
     */
    List<Long> selectMenuIdByRoleIds(List<Long> roleIds);

    /**
     * 批量查询菜单在各租户下的关联角色 ID
     *
     * @param menuIds   菜单 ID 列表
     * @param tenantIds 租户 ID 列表，为空时不限定租户
     * @return 去重后的角色 ID 列表
     * @since 5.0.0
     */
    @InterceptorIgnore(tenantLine = "true", dataPermission = "true", blockAttack = "true",
        illegalSql = "true")
    List<Long> selectRoleIdsByMenuIdsAndTenantIds(@Param("menuIds") Collection<Long> menuIds,
        @Param("tenantIds") Collection<Long> tenantIds);
}

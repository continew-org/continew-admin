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

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.continew.admin.system.model.entity.RoleDeptDO;
import top.continew.starter.data.mapper.BaseMapper;

import java.util.Collection;
import java.util.List;

/**
 * 角色和部门关联 Mapper
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface RoleDeptMapper extends BaseMapper<RoleDeptDO> {

    /**
     * 根据角色 ID 查询
     *
     * @param roleId 角色 ID
     * @return 部门 ID 列表
     */
    @Select("SELECT dept_id FROM sys_role_dept WHERE role_id = #{roleId}")
    List<Long> selectDeptIdByRoleId(@Param("roleId") Long roleId);

    /**
     * 按角色与部门集合锁定查询关联
     *
     * @param roleIds 角色 ID 集合
     * @param deptIds 部门 ID 集合
     * @return 部门 ID 列表
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT dept_id FROM sys_role_dept WHERE role_id IN
        <foreach collection="roleIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        AND dept_id IN
        <foreach collection="deptIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        ORDER BY role_id, dept_id
        FOR UPDATE
        </script>
        """)
    List<Long> selectDeptIdsByRoleIdsAndDeptIdsForUpdate(@Param("roleIds") Collection<Long> roleIds,
        @Param("deptIds") Collection<Long> deptIds);
}

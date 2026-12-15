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

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.starter.data.mapper.BaseMapper;
import top.continew.starter.extension.datapermission.annotation.DataPermission;

import java.util.Collection;
import java.util.List;

/**
 * 部门 Mapper
 *
 * <p>业务读取按部门资源范围过滤；组织完整性维护与影响集枚举使用不带数据权限的固定用途查询，
 * 二者不能互相替代。</p>
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface DeptMapper extends BaseMapper<DeptDO> {

    @DataPermission(deptId = "id")
    @DataScopeResource(DataResourceConstants.DEPT)
    @Override
    List<DeptDO> selectList(@Param(Constants.WRAPPER) Wrapper<DeptDO> queryWrapper);

    @DataPermission(deptId = "id")
    @DataScopeResource(DataResourceConstants.DEPT)
    @Override
    List<DeptDO> selectList(IPage<DeptDO> page,
        @Param(Constants.WRAPPER) Wrapper<DeptDO> queryWrapper);

    /**
     * 查询当前租户全部部门，用于补全导航层级与目标组织域
     *
     * @return 部门列表
     * @since 5.0.0
     */
    @Select("SELECT * FROM sys_dept WHERE deleted = 0")
    List<DeptDO> selectAllInternal();

    /**
     * 按 ID 查询当前租户部门，不受业务数据范围过滤
     *
     * @param ids ID 列表
     * @return 部门列表
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT * FROM sys_dept WHERE deleted = 0 AND id IN
        <foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>
        ORDER BY id
        </script>
        """)
    List<DeptDO> selectByIdsInternal(@Param("ids") Collection<Long> ids);

    /**
     * 根据 ID 锁定部门行
     *
     * @param id ID
     * @return 部门信息
     * @since 5.0.0
     */
    @Select("SELECT * FROM sys_dept WHERE deleted = 0 AND id = #{id} FOR UPDATE")
    DeptDO selectByIdForUpdate(@Param("id") Long id);

    /**
     * 按 ID 锁定并按当前用户可见范围过滤部门行
     *
     * @param ids ID 列表
     * @return 过滤后的部门列表
     * @since 5.0.0
     */
    @DataPermission(deptId = "id")
    @DataScopeResource(DataResourceConstants.DEPT)
    @Select("""
        <script>
        SELECT * FROM sys_dept WHERE deleted = 0 AND id IN
        <foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>
        ORDER BY id FOR UPDATE
        </script>
        """)
    List<DeptDO> selectByIdsForUpdateScoped(@Param("ids") Collection<Long> ids);

    /**
     * 按 ID 升序锁定部门行
     *
     * @param ids ID 列表
     * @return 被锁定的部门
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT * FROM sys_dept WHERE deleted = 0 AND id IN
        <foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>
        ORDER BY id FOR UPDATE
        </script>
        """)
    List<DeptDO> selectByIdsForUpdate(@Param("ids") Collection<Long> ids);

    /**
     * 统计同级部门名称重复数量
     *
     * @param name      名称
     * @param parentId  上级 ID
     * @param excludeId 排除的 ID
     * @return 重复数量
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT COUNT(*) FROM sys_dept
        WHERE deleted = 0 AND parent_id = #{parentId} AND name = #{name}
        <if test="excludeId != null">AND id != #{excludeId}</if>
        </script>
        """)
    int countByName(@Param("name") String name,
        @Param("parentId") Long parentId,
        @Param("excludeId") Long excludeId);

    /**
     * 查询 MySQL 下的全部下级部门
     *
     * @param id ID
     * @return 下级部门列表
     * @since 5.0.0
     */
    @Select("SELECT * FROM sys_dept WHERE deleted = 0 AND FIND_IN_SET(#{id}, ancestors)")
    List<DeptDO> selectDescendantsMysql(@Param("id") Long id);

    /**
     * 锁定 MySQL 下的全部下级部门
     *
     * @param id ID
     * @return 下级部门列表
     * @since 5.0.0
     */
    @Select("SELECT * FROM sys_dept WHERE deleted = 0 AND FIND_IN_SET(#{id}, ancestors) "
        + "ORDER BY id FOR UPDATE")
    List<DeptDO> selectDescendantsMysqlForUpdate(@Param("id") Long id);

    /**
     * 查询 PostgreSQL 下的全部下级部门
     *
     * @param id ID
     * @return 下级部门列表
     * @since 5.0.0
     */
    @Select("""
        SELECT * FROM sys_dept
        WHERE deleted = 0 AND CONCAT(ancestors, ',') LIKE CONCAT('%,', #{id}, ',%')
        """)
    List<DeptDO> selectDescendantsPostgresql(@Param("id") Long id);

    /**
     * 锁定 PostgreSQL 下的全部下级部门
     *
     * @param id ID
     * @return 下级部门列表
     * @since 5.0.0
     */
    @Select("""
        SELECT * FROM sys_dept
        WHERE deleted = 0 AND CONCAT(ancestors, ',') LIKE CONCAT('%,', #{id}, ',%')
        ORDER BY id
        FOR UPDATE
        """)
    List<DeptDO> selectDescendantsPostgresqlForUpdate(@Param("id") Long id);
}

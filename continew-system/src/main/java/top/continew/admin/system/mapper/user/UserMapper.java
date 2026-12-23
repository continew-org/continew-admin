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

package top.continew.admin.system.mapper.user;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.base.mapper.DataPermissionMapper;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.resp.user.UserDetailResp;
import top.continew.starter.encrypt.field.annotation.FieldEncrypt;
import top.continew.starter.extension.datapermission.annotation.DataPermission;

import java.io.Serializable;
import java.util.Collection;
import java.util.List;

/**
 * 用户 Mapper
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface UserMapper extends DataPermissionMapper<UserDO> {

    /**
     * 分页查询列表
     *
     * @param page         分页条件
     * @param queryWrapper 查询条件
     * @return 分页列表信息
     */
    @DataPermission(tableAlias = "t1")
    @DataScopeResource(value = DataResourceConstants.USER, tableAlias = "t1")
    IPage<UserDetailResp> selectUserPage(@Param("page") IPage<UserDO> page,
        @Param(Constants.WRAPPER) QueryWrapper<UserDO> queryWrapper);

    /**
     * 查询列表
     *
     * @param queryWrapper 查询条件
     * @return 列表信息
     */
    @DataPermission(tableAlias = "t1")
    @DataScopeResource(value = DataResourceConstants.USER, tableAlias = "t1")
    List<UserDetailResp> selectUserList(
        @Param(Constants.WRAPPER) QueryWrapper<UserDO> queryWrapper);

    @DataPermission
    @DataScopeResource(DataResourceConstants.USER)
    @Override
    List<UserDO> selectList(@Param(Constants.WRAPPER) Wrapper<UserDO> queryWrapper);

    @DataPermission
    @DataScopeResource(DataResourceConstants.USER)
    @Override
    List<UserDO> selectList(IPage<UserDO> page,
        @Param(Constants.WRAPPER) Wrapper<UserDO> queryWrapper);

    @DataPermission
    @DataScopeResource(DataResourceConstants.USER)
    @Override
    int deleteById(@Param("id") Serializable id);

    /**
     * 根据租户查询用户 ID
     *
     * <p>租户清理与启动巡检在无登录上下文时执行，不能走数据权限拦截。</p>
     *
     * @param tenantId 租户 ID
     * @return 用户 ID 列表
     * @since 5.0.0
     */
    @Select("SELECT id FROM sys_user WHERE tenant_id = #{tenantId} AND deleted = 0")
    List<Long> selectIdsByTenantId(@Param("tenantId") Long tenantId);

    /**
     * 批量查询指定租户下的用户 ID
     *
     * <p>会话刷新前批量确认用户归属，避免按不可信的会话上下文补偿外租户用户。</p>
     *
     * @param ids      用户 ID 列表
     * @param tenantId 租户 ID
     * @return 属于该租户且未删除的用户 ID 列表
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT id FROM sys_user WHERE tenant_id = #{tenantId} AND deleted = 0 AND id IN
        <foreach collection="ids" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    List<Long> selectIdsByIdsAndTenantId(@Param("ids") Collection<Long> ids,
        @Param("tenantId") Long tenantId);

    /**
     * 查询指定租户用户的部门 ID
     *
     * <p>后台补偿在用户锁内读取最新部门，避免长任务重试时沿用已过期的部门快照。</p>
     *
     * @param id       用户 ID
     * @param tenantId 租户 ID
     * @return 用户部门信息
     * @since 5.0.0
     */
    @Select("SELECT id, dept_id FROM sys_user WHERE tenant_id = #{tenantId} AND deleted = 0 AND id = #{id}")
    UserDO selectDeptByIdAndTenantId(@Param("id") Long id, @Param("tenantId") Long tenantId);

    /**
     * 根据用户名批量查询用户 ID
     *
     * <p>导入写锁解析需要识别已存在用户，不按操作者业务数据范围过滤。</p>
     *
     * @param usernames 用户名集合
     * @return 用户 ID 列表
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT id FROM sys_user WHERE deleted = 0 AND username IN
        <foreach collection="usernames" item="item" open="(" separator="," close=")">#{item}</foreach>
        </script>
        """)
    List<Long> selectIdsByUsernames(@Param("usernames") Collection<String> usernames);

    /**
     * 查询部门的直属用户 ID
     *
     * <p>部门删除、禁用与会话锁目标解析需要完整影响集，不能按操作者的业务数据范围过滤。</p>
     *
     * @param deptId 部门 ID
     * @return 用户 ID 列表
     * @since 5.0.0
     */
    @Select("SELECT id FROM sys_user WHERE dept_id = #{deptId} AND deleted = 0 ORDER BY id")
    List<Long> selectIdsByDeptId(@Param("deptId") Long deptId);

    /**
     * 统计多个部门的直属用户数
     *
     * @param deptIds 部门 ID 列表
     * @return 用户数
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT COUNT(*) FROM sys_user WHERE deleted = 0 AND
        <choose>
        <when test="deptIds != null and deptIds.size() > 0">dept_id IN
        <foreach collection="deptIds" item="item" open="(" separator="," close=")">#{item}</foreach>
        </when>
        <otherwise>1 = 0</otherwise>
        </choose>
        </script>
        """)
    long countByDeptIds(@Param("deptIds") List<Long> deptIds);

    /**
     * 根据用户名查询
     *
     * @param username 用户名
     * @return 用户信息
     */
    @Select("SELECT * FROM sys_user WHERE username = #{username} AND deleted = 0")
    UserDO selectByUsername(@Param("username") String username);

    /**
     * 根据手机号查询
     *
     * @param phone 手机号
     * @return 用户信息
     */
    @Select("SELECT * FROM sys_user WHERE phone = #{phone} AND deleted = 0")
    UserDO selectByPhone(@FieldEncrypt @Param("phone") String phone);

    /**
     * 根据邮箱查询
     *
     * @param email 邮箱
     * @return 用户信息
     */
    @Select("SELECT * FROM sys_user WHERE email = #{email} AND deleted = 0")
    UserDO selectByEmail(@FieldEncrypt @Param("email") String email);

    /**
     * 根据 ID 查询昵称
     *
     * @param id ID
     * @return 昵称
     */
    @Select("SELECT nickname FROM sys_user WHERE id = #{id} AND deleted = 0")
    String selectNicknameById(@Param("id") Long id);

    /**
     * 查询唯一字段已被占用的用户
     *
     * <p>导入需要区分占用者是否在当前数据范围内，此处按全租户查询，不带数据权限。</p>
     *
     * @param usernames 用户名列表
     * @param emails    邮箱密文列表
     * @param phones    手机号密文列表
     * @return 命中的用户（仅含 ID）
     * @since 5.0.0
     */
    @Select("""
        <script>
        SELECT id FROM sys_user
        WHERE deleted = 0 AND (
        username IN <foreach collection="usernames" item="item" open="(" separator="," close=")">#{item}</foreach>
        <if test="emails != null and !emails.isEmpty()">
        OR email IN <foreach collection="emails" item="item" open="(" separator="," close=")">#{item}</foreach>
        </if>
        <if test="phones != null and !phones.isEmpty()">
        OR phone IN <foreach collection="phones" item="item" open="(" separator="," close=")">#{item}</foreach>
        </if>
        )
        </script>
        """)
    List<UserDO> selectUniqueConflicts(@Param("usernames") List<String> usernames,
        @Param("emails") List<String> emails,
        @Param("phones") List<String> phones);
}

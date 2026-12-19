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

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.resp.file.FileStatisticsResp;
import top.continew.starter.data.mapper.BaseMapper;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 文件 Mapper
 *
 * @author Charles7c
 * @since 2.2.0
 */
public interface FileMapper extends BaseMapper<FileDO> {

    /**
     * 查询文件资源统计信息
     *
     * @return 文件资源统计信息
     */
    @Select("SELECT type, COUNT(1) number, SUM(size) size FROM sys_file WHERE deleted = 0 AND type != 0 GROUP BY type")
    List<FileStatisticsResp> statistics();

    /**
     * 分页查询回收站列表
     *
     * @param page         分页条件
     * @param queryWrapper 查询条件
     * @return 回收站分页列表信息
     */
    @Select("SELECT * FROM sys_file ${ew.customSqlSegment}")
    Page<FileDO> selectPageInRecycleBin(@Param("page") IPage<FileDO> page,
        @Param(Constants.WRAPPER) LambdaQueryWrapper<FileDO> queryWrapper);

    /**
     * 根据 ID 查询（文件已进入回收站）
     *
     * @param id ID
     * @return 文件信息
     */
    @Select("SELECT * FROM sys_file WHERE id = #{id} AND deleted = 1")
    FileDO selectByIdInRecycleBin(@Param("id") Long id);

    /**
     * 查询回收站文件列表
     *
     * @return 回收站文件列表
     */
    @Select("SELECT * FROM sys_file WHERE deleted = 1")
    List<FileDO> selectListInRecycleBin();

    /**
     * 统计回收站中（除自身外）将指定路径用作主文件路径或缩略图路径的记录数
     *
     * <p>
     * 回收站中同一物理路径可能被多条记录共享（如 A 的缩略图路径恰好等于 B 的主文件路径，
     * 批量删除时只移动一次），单独还原或永久删除任一记录前需确认该路径不再被其他回收
     * 记录引用。
     * </p>
     *
     * <p>
     * 两种命中方式拆成两个子查询分别统计，避免跨列 OR 无法命中索引：主文件路径走
     * {@code idx_file_path}，缩略图路径走 {@code idx_storage_thumbnail}。同一记录同时命中
     * 两种方式时会被重复计数，调用方仅判断是否大于 0，不影响语义。
     * </p>
     *
     * @param storageId     存储 ID
     * @param dbPath        库内路径（主文件路径或缩略图路径）
     * @param parentPath    dbPath 所在目录
     * @param thumbnailName dbPath 文件名
     * @param excludeId     排除的记录 ID（自身）
     * @param tenantId      租户 ID（启用且未忽略时传入，子查询据此显式限定租户）
     * @return 引用记录数
     */
    @Select("""
        <script>
        SELECT (SELECT COUNT(1) FROM sys_file WHERE storage_id = #{storageId}
            AND deleted = 1 AND id != #{excludeId} AND path = #{dbPath}
            <if test="tenantId != null">AND tenant_id = #{tenantId}</if>)
            + (SELECT COUNT(1) FROM sys_file WHERE storage_id = #{storageId}
            AND deleted = 1 AND id != #{excludeId} AND parent_path = #{parentPath}
            AND thumbnail_name = #{thumbnailName}
            <if test="tenantId != null">AND tenant_id = #{tenantId}</if>)
        </script>""")
    long countRecycleBinReferences(@Param("storageId") Long storageId,
        @Param("dbPath") String dbPath,
        @Param("parentPath") String parentPath,
        @Param("thumbnailName") String thumbnailName,
        @Param("excludeId") Long excludeId,
        @Param("tenantId") Long tenantId);

    /**
     * 从回收站恢复文件
     *
     * @param id         ID
     * @param userId     用户 ID
     * @param updateTime 修改时间
     * @return 受影响行数
     */
    @Update("UPDATE sys_file SET deleted = 0, update_user = #{userId}, update_time = #{updateTime} WHERE id = #{id} AND deleted = 1")
    int restoreInRecycleBin(@Param("id") Long id, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 逻辑删除有效文件（进入回收站）
     *
     * @param ids        ID 列表
     * @param userId     用户 ID
     * @param updateTime 修改时间
     * @return 受影响行数
     */
    int softDeleteActiveByIds(@Param("ids") List<Long> ids, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 删除有效文件（不进入回收站）
     *
     * @param ids        ID 列表
     * @param userId     用户 ID
     * @param updateTime 修改时间
     * @return 受影响行数
     */
    int deleteWithoutRecycleBin(@Param("ids") List<Long> ids, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 彻底删除回收站文件
     *
     * @param ids        ID 列表
     * @param userId     用户 ID
     * @param updateTime 修改时间
     * @return 受影响行数
     */
    int deleteRecycledByIds(@Param("ids") List<Long> ids, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);

    /**
     * 按指定 ID 清空回收站记录
     *
     * @param ids        ID 列表
     * @param userId     用户 ID
     * @param updateTime 修改时间
     * @return 受影响行数
     */
    int cleanRecycleBinByIds(@Param("ids") List<Long> ids, @Param("userId") Long userId,
        @Param("updateTime") LocalDateTime updateTime);
}

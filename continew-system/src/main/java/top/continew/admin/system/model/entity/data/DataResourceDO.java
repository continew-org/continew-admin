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

package top.continew.admin.system.model.entity.data;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import top.continew.admin.common.base.model.entity.BaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import java.io.Serial;

/**
 * 数据资源实体
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@TableName("sys_data_resource")
public class DataResourceDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 资源标识
     */
    private String resourceKey;

    /**
     * 资源名称
     */
    private String name;

    /**
     * 关联菜单 ID
     */
    private Long menuId;

    /**
     * 表名
     */
    private String tableName;

    /**
     * ID 列
     */
    private String idColumn;

    /**
     * 部门列
     */
    private String deptColumn;

    /**
     * 数据归属人列
     */
    private String ownerColumn;

    /**
     * 租户管理员是否豁免数据规则
     */
    private Boolean adminExempt;

    /**
     * 描述
     */
    private String description;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;

    /**
     * 排序
     */
    private Integer sort;
}

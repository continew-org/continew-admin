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
import top.continew.admin.system.enums.DataMaskTypeEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;

import java.io.Serial;

/**
 * 数据资源字段实体
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@TableName("sys_data_resource_field")
public class DataResourceFieldDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 资源 ID
     */
    private Long resourceId;

    /**
     * 字段标识
     */
    private String fieldKey;

    /**
     * 字段名称
     */
    private String fieldName;

    /**
     * 列名
     */
    private String columnName;

    /**
     * 值类型
     */
    private DataValueTypeEnum valueType;

    /**
     * 支持的运算符（逗号分隔，为空表示不限制）
     */
    private String operators;

    /**
     * 列值是否加密存储
     */
    private Boolean encrypted;

    /**
     * 是否允许写入（系统维护字段不可写）
     */
    private Boolean writable;

    /**
     * 脱敏类型
     */
    private DataMaskTypeEnum maskType;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;

    /**
     * 排序
     */
    private Integer sort;

    /**
     * 是否允许使用指定运算符
     *
     * @param operator 运算符
     * @return true：允许；false：不允许
     */
    public boolean supports(DataRuleOperatorEnum operator) {
        if (operator == null) {
            return false;
        }
        if (this.operators == null || this.operators.isBlank()) {
            return true;
        }
        for (String value : this.operators.split(",")) {
            if (operator.getValue().equals(value.trim())) {
                return true;
            }
        }
        return false;
    }
}

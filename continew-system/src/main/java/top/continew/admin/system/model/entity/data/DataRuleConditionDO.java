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
import top.continew.admin.system.enums.DataRuleLogicEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;

import java.io.Serial;

/**
 * 数据规则条件实体
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@TableName("sys_data_rule_condition")
public class DataRuleConditionDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 规则 ID
     */
    private Long ruleId;

    /**
     * 字段标识
     */
    private String fieldKey;

    /**
     * 运算符
     */
    private DataRuleOperatorEnum operator;

    /**
     * 值类型
     */
    private DataValueTypeEnum valueType;

    /**
     * 值来源
     */
    private DataValueSourceEnum valueSource;

    /**
     * 条件值
     */
    private String value;

    /**
     * 与上一个条件的逻辑关系
     */
    private DataRuleLogicEnum logic;

    /**
     * 排序
     */
    private Integer sort;
}

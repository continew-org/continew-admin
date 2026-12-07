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

package top.continew.admin.system.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;
import top.continew.starter.core.enums.BaseEnum;

/**
 * 数据规则条件运算符枚举
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum DataRuleOperatorEnum implements BaseEnum<String> {

    /**
     * 等于
     */
    EQ("EQ", "=", "等于", false),

    /**
     * 不等于
     */
    NE("NE", "!=", "不等于", false),

    /**
     * 大于
     */
    GT("GT", ">", "大于", false),

    /**
     * 大于等于
     */
    GE("GE", ">=", "大于等于", false),

    /**
     * 小于
     */
    LT("LT", "<", "小于", false),

    /**
     * 小于等于
     */
    LE("LE", "<=", "小于等于", false),

    /**
     * 包含
     */
    LIKE("LIKE", "LIKE", "包含", false),

    /**
     * 不包含
     */
    NOT_LIKE("NOT_LIKE", "NOT LIKE", "不包含", false),

    /**
     * 属于
     */
    IN("IN", "IN", "属于", false),

    /**
     * 不属于
     */
    NOT_IN("NOT_IN", "NOT IN", "不属于", false),

    /**
     * 为空
     */
    IS_NULL("IS_NULL", "IS NULL", "为空", true),

    /**
     * 不为空
     */
    IS_NOT_NULL("IS_NOT_NULL", "IS NOT NULL", "不为空", true),;

    private final String value;
    private final String symbol;
    private final String description;
    private final boolean valueIgnored;

    /**
     * 是否可用于密文列的等值比较
     *
     * @return true：可用；false：不可用
     */
    public boolean supportsEncrypted() {
        return this == EQ || this == NE || this == IN || this == NOT_IN;
    }

    /**
     * 运算符是否适用于指定字段值类型
     *
     * @param valueType 字段值类型
     * @return true：适用；false：不适用
     */
    public boolean supports(DataValueTypeEnum valueType) {
        if (valueType == null) {
            return false;
        }
        return switch (this) {
            case LIKE, NOT_LIKE -> valueType == DataValueTypeEnum.STRING;
            case GT, GE, LT, LE ->
                valueType == DataValueTypeEnum.NUMBER || valueType == DataValueTypeEnum.DATE;
            default -> true;
        };
    }
}

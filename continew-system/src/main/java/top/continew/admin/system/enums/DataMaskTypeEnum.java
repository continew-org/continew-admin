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
 * 数据字段脱敏类型枚举
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum DataMaskTypeEnum implements BaseEnum<String> {

    /**
     * 默认
     */
    DEFAULT("DEFAULT", "默认"),

    /**
     * 手机号码
     */
    MOBILE_PHONE("MOBILE_PHONE", "手机号码"),

    /**
     * 邮箱
     */
    EMAIL("EMAIL", "邮箱"),

    /**
     * 身份证号码
     */
    ID_CARD("ID_CARD", "身份证号码"),

    /**
     * 姓名
     */
    CHINESE_NAME("CHINESE_NAME", "姓名"),;

    private final String value;
    private final String description;
}

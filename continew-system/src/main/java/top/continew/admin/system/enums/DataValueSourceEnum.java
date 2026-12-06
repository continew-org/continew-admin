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
 * 数据规则条件值来源枚举
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum DataValueSourceEnum implements BaseEnum<String> {

    /**
     * 固定值
     */
    FIXED("FIXED", "固定值"),

    /**
     * 当前用户
     */
    CURRENT_USER("CURRENT_USER", "当前用户"),

    /**
     * 当前部门
     */
    CURRENT_DEPT("CURRENT_DEPT", "当前部门"),

    /**
     * 当前用户角色
     */
    CURRENT_ROLE("CURRENT_ROLE", "当前用户角色"),;

    private final String value;
    private final String description;
}

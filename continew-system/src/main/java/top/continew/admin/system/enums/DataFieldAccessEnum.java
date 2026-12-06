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
import top.continew.admin.common.constant.UiConstants;
import top.continew.starter.core.enums.BaseEnum;

/**
 * 数据字段访问权限枚举
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Getter
@RequiredArgsConstructor
public enum DataFieldAccessEnum implements BaseEnum<Integer> {

    /**
     * 读写
     */
    READ_WRITE(1, "读写", UiConstants.COLOR_SUCCESS),

    /**
     * 只读
     */
    READ_ONLY(2, "只读", UiConstants.COLOR_PRIMARY),

    /**
     * 脱敏
     */
    MASK(3, "脱敏", UiConstants.COLOR_WARNING),

    /**
     * 隐藏
     */
    HIDDEN(4, "隐藏", UiConstants.COLOR_ERROR),;

    private final Integer value;
    private final String description;
    private final String color;
}

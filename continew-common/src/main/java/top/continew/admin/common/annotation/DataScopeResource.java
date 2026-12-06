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

package top.continew.admin.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 数据规则资源标记
 *
 * <p>与 Starter 的 {@code @DataPermission} 配合使用，声明当前查询对应哪个数据资源，
 * 以便在原有数据范围之外叠加角色自定义数据规则。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Documented
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface DataScopeResource {

    /**
     * 资源标识
     *
     * @return 资源标识
     */
    String value();

    /**
     * 表别名
     *
     * @return 表别名
     */
    String tableAlias() default "";
}

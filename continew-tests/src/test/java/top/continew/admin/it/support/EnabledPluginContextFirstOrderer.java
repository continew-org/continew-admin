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

package top.continew.admin.it.support;

import org.junit.jupiter.api.ClassDescriptor;
import org.junit.jupiter.api.ClassOrderer;
import org.junit.jupiter.api.ClassOrdererContext;

import java.util.Comparator;

/**
 * 将启用态插件路由测试排在最前。
 *
 * <p>
 * 该测试需要独立的 Spring 上下文，其初始化会清理默认上下文已注册的 CosID 机器号；
 * 先于默认上下文启动则不会影响后续集成测试。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
public class EnabledPluginContextFirstOrderer implements ClassOrderer {

    private static final String ENABLED_PLUGIN_TEST =
        "top.continew.admin.it.system.RouteInventoryEnabledPluginIntegrationTest";

    @Override
    public void orderClasses(ClassOrdererContext context) {
        context.getClassDescriptors().sort(Comparator.comparingInt(this::priority));
    }

    private int priority(ClassDescriptor descriptor) {
        return ENABLED_PLUGIN_TEST.equals(descriptor.getTestClass().getName()) ? 0 : 1;
    }
}

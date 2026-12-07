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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import top.continew.admin.it.BaseIntegrationTest;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调度插件启用状态路由测试。
 *
 * <p>
 * 使用独立 Spring 上下文打开 {@code snail-job.enabled}，从真实 HandlerMapping 断言
 * 调度控制器注册、禁用兜底控制器不注册，防止入口矩阵只覆盖默认关闭状态。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
// 第二套上下文不参与 CosID 机器号守护，否则同一 JVM 内的默认上下文会丢失机器号
@TestPropertySource(properties = {"snail-job.enabled=true",
    "cosid.namespace=continew-admin-route-enabled", "cosid.machine.guarder.enabled=false"})
class RouteInventoryEnabledPluginIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void schedulePluginRoutesReplaceDisabledFallback() {
        Set<String> scheduleHandlers = handlerMapping.getHandlerMethods()
            .values()
            .stream()
            .map(HandlerMethod::getBeanType)
            .filter(type -> type.getName().startsWith("top.continew.admin.schedule"))
            .map(Class::getSimpleName)
            .collect(Collectors.toSet());
        Set<String> handlerNames = handlerMapping.getHandlerMethods()
            .values()
            .stream()
            .filter(handler -> handler.getBeanType()
                .getName()
                .startsWith("top.continew.admin.schedule"))
            .map(handler -> handler.getBeanType().getSimpleName() + "#" + handler.getMethod()
                .getName())
            .collect(Collectors.toSet());

        assertThat(scheduleHandlers).containsExactlyInAnyOrder("JobController", "JobLogController");
        assertThat(handlerNames).containsExactlyInAnyOrder("JobController#page",
            "JobController#listGroup", "JobController#create", "JobController#update",
            "JobController#updateStatus", "JobController#delete", "JobController#trigger",
            "JobLogController#page", "JobLogController#stop", "JobLogController#retry");
    }
}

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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 调度插件启用状态路由测试。
 *
 * <p>
 * 使用独立 Spring 上下文打开 {@code snail-job.enabled}，从真实 HandlerMapping 输出完整
 * 启用态路由清单并与独立基线逐行比较，断言调度控制器注册、禁用兜底控制器不再注册，
 * 防止入口矩阵只覆盖默认关闭状态。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
// 第二套上下文不参与 CosID 机器号守护，否则同一 JVM 内的默认上下文会丢失机器号
@TestPropertySource(properties = {"snail-job.enabled=true",
    "cosid.namespace=continew-admin-route-enabled", "cosid.machine.guarder.enabled=false"})
class RouteInventoryEnabledPluginIntegrationTest extends BaseIntegrationTest {

    private static final Path SNAPSHOT_PATH =
        Path.of("src/test/resources/data-permission/route-inventory-enabled.txt");

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void schedulePluginRoutesReplaceDisabledFallback() throws IOException {
        List<String> actual = RouteInventorySupport.collect(handlerMapping);
        Path actualFile = Path.of("target", "route-inventory-enabled-actual.txt");
        Files.createDirectories(actualFile.getParent());
        Files.write(actualFile, actual);

        List<String> expected = Files.readAllLines(SNAPSHOT_PATH);
        assertThat(actual).as("调度启用态路由清单与基线不一致，实际结果见 %s", actualFile.toAbsolutePath())
            .containsExactlyElementsOf(expected);
        assertThat(actual).as("调度启用后不得再注册禁用兜底控制器")
            .noneMatch(line -> line.endsWith(" -> DefaultController#error"));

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

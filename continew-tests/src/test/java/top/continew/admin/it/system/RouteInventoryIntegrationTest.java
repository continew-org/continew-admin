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
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.condition.ParamsRequestCondition;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import top.continew.admin.it.BaseIntegrationTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 业务路由清单快照测试。
 *
 * <p>
 * 从真实 {@link RequestMappingHandlerMapping} 枚举 {@code top.continew.admin} 下的处理映射，
 * 保留请求方法、路径、参数、请求头、consumes/produces 与处理方法，按稳定顺序与基线快照逐行比较。
 * 新增、删除或修改路由而未同步清单时测试失败，实际结果写入 {@code target/route-inventory-actual.txt}
 * 供比对。快照运行于 dev 配置，调度插件默认关闭，清单包含 {@code DefaultController#error} 的
 * 禁用兜底路由；启用状态的 Handler 由 {@code EntryClassificationMatrixTest} 与
 * {@code RouteInventoryEnabledPluginIntegrationTest} 单独登记。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class RouteInventoryIntegrationTest extends BaseIntegrationTest {

    private static final String SNAPSHOT_PATH =
        "src/test/resources/data-permission/route-inventory.txt";

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Test
    void inventoryMatchesBaseline() throws IOException {
        List<String> actual = collectInventory();
        Path actualFile = Path.of("target", "route-inventory-actual.txt");
        Files.createDirectories(actualFile.getParent());
        Files.write(actualFile, actual);

        List<String> expected = Files.readAllLines(Path.of(SNAPSHOT_PATH));
        assertThat(actual).as("业务路由清单与基线不一致，实际结果见 %s", actualFile.toAbsolutePath())
            .containsExactlyElementsOf(expected);
    }

    private List<String> collectInventory() {
        return handlerMapping.getHandlerMethods()
            .entrySet()
            .stream()
            .filter(
                entry -> entry.getValue().getBeanType().getName().startsWith("top.continew.admin"))
            .map(entry -> describe(entry.getKey(), entry.getValue()))
            .sorted()
            .toList();
    }

    private String describe(RequestMappingInfo info, HandlerMethod handler) {
        String methods = info.getMethodsCondition()
            .getMethods()
            .stream()
            .map(RequestMethod::name)
            .sorted()
            .collect(Collectors.joining(","));
        String paths = info.getPathPatternsCondition() == null ? String.valueOf(info
            .getPatternsCondition().getPatterns())
            : info.getPathPatternsCondition().getPatternValues().stream().sorted().collect(
                Collectors.joining("|"));
        StringBuilder line = new StringBuilder();
        line.append('[').append(methods).append("] ").append(paths);
        appendParams(line, info.getParamsCondition());
        appendExpressions(line, "headers", info.getHeadersCondition().getExpressions());
        appendMediaTypes(line, "consumes", info.getConsumesCondition().getConsumableMediaTypes());
        appendMediaTypes(line, "produces", info.getProducesCondition().getProducibleMediaTypes());
        line.append(" -> ")
            .append(handler.getBeanType().getSimpleName())
            .append('#')
            .append(handler.getMethod().getName());
        return line.toString();
    }

    private void appendParams(StringBuilder line, ParamsRequestCondition condition) {
        appendExpressions(line, "params", condition.getExpressions());
    }

    private void appendExpressions(StringBuilder line,
        String name,
        Collection<?> expressions) {
        if (expressions.isEmpty()) {
            return;
        }
        String value = expressions.stream()
            .map(Object::toString)
            .sorted()
            .collect(Collectors.joining(","));
        line.append(' ').append(name).append("=[").append(value).append(']');
    }

    private void appendMediaTypes(StringBuilder line, String name, Set<MediaType> mediaTypes) {
        if (mediaTypes.isEmpty()) {
            return;
        }
        String value = mediaTypes.stream()
            .map(MediaType::toString)
            .sorted()
            .collect(Collectors.joining(","));
        line.append(' ').append(name).append("=[").append(value).append(']');
    }
}

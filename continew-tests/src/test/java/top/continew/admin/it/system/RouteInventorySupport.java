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

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.condition.ParamsRequestCondition;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 业务路由清单序列化工具
 *
 * <p>
 * 默认态与调度启用态共享同一序列化口径，保证两份路由快照可逐行比对。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
final class RouteInventorySupport {

    private RouteInventorySupport() {
    }

    static List<String> collect(RequestMappingHandlerMapping handlerMapping) {
        return handlerMapping.getHandlerMethods()
            .entrySet()
            .stream()
            .filter(
                entry -> entry.getValue().getBeanType().getName().startsWith("top.continew.admin"))
            .map(entry -> describe(entry.getKey(), entry.getValue()))
            .sorted()
            .toList();
    }

    private static String describe(RequestMappingInfo info, HandlerMethod handler) {
        String methods = info.getMethodsCondition()
            .getMethods()
            .stream()
            .map(RequestMethod::name)
            .sorted()
            .collect(Collectors.joining(","));
        String paths = info.getPatternValues()
            .stream()
            .sorted()
            .collect(Collectors.joining("|"));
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

    private static void appendParams(StringBuilder line, ParamsRequestCondition condition) {
        appendExpressions(line, "params", condition.getExpressions());
    }

    private static void appendExpressions(StringBuilder line,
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

    private static void appendMediaTypes(StringBuilder line, String name,
        Set<MediaType> mediaTypes) {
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

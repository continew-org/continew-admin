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

package top.continew.admin.auth.support;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * 请求路径规范化工具
 *
 * <p>客户端访问边界按路径规则判定，必须与 Web 容器最终路由到的路径一致，否则 {@code deny-path}
 * 可被路径变形绕过。这里依次去掉路径参数（{@code ;xxx}）、做百分号解码、折叠重复斜杠并解析
 * {@code .} 与 {@code ..} 段。编码的分号（{@code %3B}）解码后是普通字符还是路径参数分隔符，
 * 各层组件理解不一，无法得出唯一的路由路径，直接视为非法。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
public final class RequestPaths {

    private RequestPaths() {
    }

    /**
     * 规范化请求路径
     *
     * @param path 去掉应用上下文前缀后的原始请求路径（未解码）
     * @return 以 {@code /} 开头、无尾部斜杠的规范路径；百分号编码非法或含编码分号时返回 {@code null}
     */
    public static String normalize(String path) {
        String decoded;
        try {
            decoded = URLDecoder.decode(stripPathParameters(path).replace("+", "%2B"),
                StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (decoded.indexOf(';') >= 0) {
            return null;
        }
        Deque<String> segments = new ArrayDeque<>();
        for (String segment : decoded.split("/")) {
            if (segment.isEmpty() || ".".equals(segment)) {
                continue;
            }
            if ("..".equals(segment)) {
                segments.pollLast();
            } else {
                segments.addLast(segment);
            }
        }
        return "/" + String.join("/", segments);
    }

    private static String stripPathParameters(String path) {
        if (path.indexOf(';') < 0) {
            return path;
        }
        StringBuilder builder = new StringBuilder(path.length());
        boolean skipping = false;
        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);
            if (c == '/') {
                skipping = false;
            } else if (c == ';') {
                skipping = true;
            }
            if (!skipping) {
                builder.append(c);
            }
        }
        return builder.toString();
    }
}

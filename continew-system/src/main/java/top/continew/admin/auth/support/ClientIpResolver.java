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

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.starter.auth.refresh.token.autoconfigure.RefreshTokenProperties;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;

/**
 * 可信来源 IP 解析器
 *
 * <p>与 Refresh Token 刷新限流使用同一套可信代理配置
 * （{@code continew-starter.refresh-token.trusted-proxy-addresses} 与
 * {@code trusted-proxy-hops}），保证限流与客户端 IP 白名单对「来源 IP」的判定一致：
 * 只有直连对端位于可信代理列表时才解析 {@code X-Forwarded-For}，并从右向左按跳数取值，
 * 客户端自行伪造的左侧地址不会被采信。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class ClientIpResolver {

    private static final String FORWARDED_FOR = "X-Forwarded-For";

    private final RefreshTokenProperties properties;

    /**
     * 解析请求的可信来源 IP
     *
     * @param request 当前请求
     * @return 来源 IP 文本；经可信代理转发时可能不是合法 IP 字面量，由调用方按未命中处理
     */
    public String resolve(HttpServletRequest request) {
        String remoteAddress = request.getRemoteAddr();
        int trustedProxyHops = properties.getTrustedProxyHops();
        if (trustedProxyHops <= 0 || !properties.getTrustedProxyAddresses()
            .contains(remoteAddress)) {
            return remoteAddress;
        }
        String forwardedFor = request.getHeader(FORWARDED_FOR);
        if (StrUtil.isBlank(forwardedFor)) {
            return remoteAddress;
        }
        List<String> addresses = StrUtil.splitTrim(forwardedFor, ',')
            .stream()
            .filter(StrUtil::isNotBlank)
            .toList();
        int clientIndex = addresses.size() - trustedProxyHops;
        return clientIndex < 0 ? remoteAddress : addresses.get(clientIndex);
    }
}

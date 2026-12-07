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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import top.continew.starter.auth.refresh.token.autoconfigure.RefreshTokenProperties;

import java.util.List;

/**
 * 可信来源 IP 解析单元测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class ClientIpResolverTest {

    private RefreshTokenProperties properties;
    private ClientIpResolver resolver;

    @BeforeEach
    void setUp() {
        properties = new RefreshTokenProperties();
        resolver = new ClientIpResolver(properties);
    }

    @Test
    void shouldUseRemoteAddressWhenNoProxyIsTrusted() {
        MockHttpServletRequest request = request("198.51.100.1", "203.0.113.5");

        assertEquals("198.51.100.1", resolver.resolve(request));
    }

    @Test
    void shouldIgnoreForwardedForFromUntrustedPeerEvenWhenHopsConfigured() {
        properties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        properties.setTrustedProxyHops(1);
        MockHttpServletRequest request = request("198.51.100.1", "203.0.113.5");

        assertEquals("198.51.100.1", resolver.resolve(request));
    }

    @Test
    void shouldIgnoreForwardedForWhenHopsIsZero() {
        properties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        properties.setTrustedProxyHops(0);
        MockHttpServletRequest request = request("10.0.0.1", "203.0.113.5");

        assertEquals("10.0.0.1", resolver.resolve(request));
    }

    @Test
    void shouldPickAddressFromTheRightByHops() {
        properties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        properties.setTrustedProxyHops(1);

        // 左侧是客户端自行填写的伪造值，可信代理追加在最右侧
        assertEquals("198.51.100.9", resolver.resolve(request("10.0.0.1",
            "203.0.113.5, 198.51.100.9")));

        properties.setTrustedProxyHops(2);
        assertEquals("203.0.113.5", resolver.resolve(request("10.0.0.1",
            "1.1.1.1, 203.0.113.5, 10.0.0.2")));
    }

    @Test
    void shouldFallBackToRemoteAddressWhenForwardedChainIsShorterThanHops() {
        properties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        properties.setTrustedProxyHops(3);

        assertEquals("10.0.0.1", resolver.resolve(request("10.0.0.1", "203.0.113.5")));
        assertEquals("10.0.0.1", resolver.resolve(request("10.0.0.1", " , ")));
        assertEquals("10.0.0.1", resolver.resolve(request("10.0.0.1", null)));
    }

    private MockHttpServletRequest request(String remoteAddress, String forwardedFor) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr(remoteAddress);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return request;
    }
}

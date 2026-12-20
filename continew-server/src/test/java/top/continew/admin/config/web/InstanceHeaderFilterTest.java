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

package top.continew.admin.config.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 实例标识响应头过滤器测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class InstanceHeaderFilterTest {

    @Test
    void shouldNotWriteHeaderWhenDisabled() throws Exception {
        InstanceHeaderProperties properties = new InstanceHeaderProperties();
        InstanceHeaderFilter filter = new InstanceHeaderFilter(properties);
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/"), response,
            new MockFilterChain());

        assertThat(response.getHeader(InstanceHeaderFilter.HEADER_NAME)).isNull();
    }

    @Test
    void shouldWriteHeaderForSuccessfulAndFailedResponsesWhenEnabled() throws Exception {
        InstanceHeaderProperties properties = new InstanceHeaderProperties();
        properties.setEnabled(true);
        InstanceHeaderFilter filter = new InstanceHeaderFilter(properties);
        MockHttpServletResponse successResponse = new MockHttpServletResponse();
        MockHttpServletRequest errorRequest = new MockHttpServletRequest("GET", "/system/user");
        MockHttpServletResponse errorResponse = new MockHttpServletResponse();

        filter.doFilter(new MockHttpServletRequest("GET", "/"), successResponse,
            new MockFilterChain());
        assertThatThrownBy(
            () -> filter.doFilter(errorRequest, errorResponse,
                InstanceHeaderFilterTest::rejectForbidden))
            .isInstanceOf(IllegalStateException.class);

        String instanceId = successResponse.getHeader(InstanceHeaderFilter.HEADER_NAME);
        assertThat(instanceId).isNotBlank();
        assertThat(errorResponse.getHeader(InstanceHeaderFilter.HEADER_NAME))
            .isEqualTo(instanceId);
    }

    private static void rejectForbidden(ServletRequest request, ServletResponse response) {
        ((HttpServletResponse) response).setStatus(403);
        throw new IllegalStateException("forbidden");
    }
}

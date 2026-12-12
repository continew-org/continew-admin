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

package top.continew.admin.it.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.dev33.satoken.exception.SaTokenContextException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.config.satoken.SaExtensionInterceptor;

/**
 * Sa-Token 扩展拦截器上下文清理测试。
 *
 * <p>
 * 覆盖正常完成与 preHandle 异常两条链路：线程本地上下文必须在请求结束时清除，
 * 异常链路即使 Spring 不再回调 afterCompletion，也要在抛出前清除。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class SaExtensionInterceptorTest {

    @AfterEach
    void tearDown() {
        UserContextHolder.clearContext();
    }

    @Test
    void afterCompletionClearsContext() {
        SaExtensionInterceptor interceptor = interceptor(handle -> {
        });
        setContext();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Object handler = new Object();

        assertThatCode(() -> interceptor.afterCompletion(request, response, handler, null))
            .doesNotThrowAnyException();
        assertThatThrownBy(UserContextHolder::getContext)
            .as("请求完成后线程本地上下文必须已清除")
            .isInstanceOf(SaTokenContextException.class);
    }

    @Test
    void preHandleExceptionClearsContextBeforeRethrow() {
        SaExtensionInterceptor interceptor = interceptor(handle -> {
            throw new IllegalStateException("auth failure");
        });
        setContext();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        Object handler = new Object();

        assertThatThrownBy(() -> interceptor.preHandle(request, response, handler))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("auth failure");
        assertThatThrownBy(UserContextHolder::getContext)
            .as("preHandle 异常后线程本地上下文必须已清除")
            .isInstanceOf(SaTokenContextException.class);
    }

    private SaExtensionInterceptor interceptor(
        cn.dev33.satoken.fun.SaParamFunction<Object> auth) {
        return new SaExtensionInterceptor(auth, null, null, null, null, null, null);
    }

    private void setContext() {
        UserContext context = new UserContext();
        context.setId(1L);
        UserContextHolder.setContext(context, false);
        assertThat(UserContextHolder.getContext()).isNotNull();
    }
}

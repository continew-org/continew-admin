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

package top.continew.admin.config.i18n;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.HandlerInterceptor;
import top.continew.starter.web.autoconfigure.response.GlobalResponseBodyAdvice;
import top.continew.starter.web.autoconfigure.response.GlobalResponseProperties;
import top.continew.starter.web.model.DefaultGlobalResponseFactory;
import top.continew.starter.web.model.R;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 请求语言与 Starter 默认响应的 MVC 契约
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AdminLocaleResolverTest {

    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messages.setFallbackToSystemLocale(false);
        GlobalResponseProperties properties = new GlobalResponseProperties();
        properties.setI18n(true);
        properties.setDefaultSuccessMsg("操作成功");
        properties.setDefaultErrorMsg("服务器异常，请联系管理员");
        GlobalResponseBodyAdvice advice =
            new GlobalResponseBodyAdvice(properties, new DefaultGlobalResponseFactory(), messages);
        mvc = MockMvcBuilders.standaloneSetup(new Probe())
            .setLocaleResolver(new AdminLocaleResolver())
            .addInterceptors(new HandlerInterceptor() {

                @Override
                public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                    Object handler) {
                    request.setAttribute("initialLanguage",
                        LocaleContextHolder.getLocale().toLanguageTag());
                    if (request.getAttribute("verifiedLocale") instanceof Locale preference) {
                        request.setAttribute(AdminLocaleResolver.PREFERENCE_ATTRIBUTE, preference);
                    }
                    return true;
                }
            }).setControllerAdvice(advice).build();
    }

    @Test
    void earlyResolutionDoesNotFreezeTheLocaleAndExplicitOverridesDoNotPersist() throws Exception {
        mvc.perform(get("/probe").header(HttpHeaders.ACCEPT_LANGUAGE, "en")
            .requestAttr("verifiedLocale", Locale.SIMPLIFIED_CHINESE))
            .andExpect(status().isOk()).andExpect(jsonPath("$.code").value("0"))
            .andExpect(jsonPath("$.data").value("en-US"))
            .andExpect(jsonPath("$.msg").value("操作成功"));
        mvc.perform(get("/probe").param("locale", "en_US").requestAttr("verifiedLocale",
            Locale.SIMPLIFIED_CHINESE))
            .andExpect(jsonPath("$.msg").value("Operation successful"));
        mvc.perform(get("/probe").requestAttr("verifiedLocale", Locale.SIMPLIFIED_CHINESE))
            .andExpect(jsonPath("$.msg").value("操作成功"));
    }

    @Test
    void handlesMultipleHeaderLinesAndDoesNotOpenAnAnonymousSession() throws Exception {
        MockHttpServletRequest request = mvc
            .perform(get("/probe").header(HttpHeaders.ACCEPT_LANGUAGE, "zh;q=0.2", "en;q=0.8"))
            .andExpect(jsonPath("$.msg").value("Operation successful")).andReturn().getRequest();
        assertThat(request.getSession(false)).isNull();
        mvc.perform(get("/probe")).andExpect(jsonPath("$.msg").value("操作成功"));
        mvc.perform(get("/probe").param("locale", "fr").header(HttpHeaders.ACCEPT_LANGUAGE, "en"))
            .andExpect(jsonPath("$.msg").value("操作成功"));
    }

    @Test
    void handlesUnavailableHeaderEnumerationWithoutOverridingHigherPrioritySources() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeaders(HttpHeaders.ACCEPT_LANGUAGE)).thenReturn(null);
        AdminLocaleResolver resolver = new AdminLocaleResolver();
        when(request.getParameter("locale")).thenReturn("en");
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.US);
        when(request.getParameter("locale")).thenReturn(null);
        when(request.getAttribute(AdminLocaleResolver.PREFERENCE_ATTRIBUTE)).thenReturn(Locale.US);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.US);
        verify(request, never()).getHeaders(HttpHeaders.ACCEPT_LANGUAGE);
        when(request.getAttribute(AdminLocaleResolver.PREFERENCE_ATTRIBUTE)).thenReturn(null);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.SIMPLIFIED_CHINESE);
    }

    @Test
    void unknownResponseCodeAndExplicitDetailsSurviveTheRealAdvice() throws Exception {
        mvc.perform(get("/unknown").param("locale", "en"))
            .andExpect(jsonPath("$.code").value("599"))
            .andExpect(jsonPath("$.msg").value("服务器异常，请联系管理员"));
        mvc.perform(get("/detail").param("locale", "en")).andExpect(jsonPath("$.code").value("1"))
            .andExpect(jsonPath("$.msg").value("用户原文"));
    }

    @RestController
    static class Probe {

        @GetMapping("/probe")
        R<String> probe(HttpServletRequest request) {
            return new R<>("0", "操作成功", (String) request.getAttribute("initialLanguage"));
        }

        @GetMapping("/unknown")
        R<Void> unknown() {
            return new R<>("599", "服务器异常，请联系管理员");
        }

        @GetMapping("/detail")
        R<Void> detail() {
            return new R<>("1", "用户原文");
        }
    }
}

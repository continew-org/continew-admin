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

import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.LocaleResolver;
import top.continew.admin.common.i18n.SupportedLocales;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Collections;
import java.util.Enumeration;
import java.util.Locale;

/**
 * 仅从请求参数和 Accept-Language 协商语言。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component(DispatcherServlet.LOCALE_RESOLVER_BEAN_NAME)
public class AdminLocaleResolver implements LocaleResolver {

    private static final String PARAMETER = "locale";

    @Override
    public Locale resolveLocale(HttpServletRequest request) {
        String explicit = request.getParameter(PARAMETER);
        if (explicit != null && !explicit.isBlank()) {
            return SupportedLocales.select(explicit, null);
        }
        Enumeration<String> headers = request.getHeaders(HttpHeaders.ACCEPT_LANGUAGE);
        String header = headers == null ? null : String.join(",", Collections.list(headers));
        return SupportedLocales.select(null, header);
    }

    @Override
    public void setLocale(HttpServletRequest request, @Nullable HttpServletResponse response,
        @Nullable Locale locale) {
        throw new UnsupportedOperationException("请求语言只读，请通过 locale 参数或 Accept-Language 指定");
    }
}

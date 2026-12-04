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

package top.continew.admin.common.i18n;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import top.continew.admin.common.config.exception.AdminGlobalExceptionHandler;
import top.continew.admin.common.config.exception.RefreshTokenExceptionHandler;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BaseException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.ratelimiter.exception.RateLimiterException;
import top.continew.starter.web.model.R;

import java.util.Locale;

/**
 * 业务拒绝的诊断原文、响应语言、类型与协议码契约
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AdminMessagesTest {

    private final LocaleContext previousLocale = LocaleContextHolder.getLocaleContext();
    private final AdminGlobalExceptionHandler handler = new AdminGlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @AfterEach
    void restoreLocale() {
        LocaleContextHolder.setLocaleContext(previousLocale);
    }

    @Test
    void responseInterpolatesUserTextExactlyOnceAndKeepsTheDiagnostic() {
        LocaleContextHolder.setLocale(Locale.US);
        String title = "O'Brien {0} auth.session.idle 中文";
        BusinessException error = assertThrows(BusinessException.class,
            () -> AdminMessages.check(true, "system.menu.titleDuplicate", title));
        assertThat(error.getMessage()).isEqualTo("标题为 [" + title + "] 的菜单已存在");
        R english = handler.handleBusinessException(error, request);
        assertThat(english.getCode()).isEqualTo("system.menu.titleDuplicate");
        assertThat(english.getMsg()).isEqualTo("A menu titled [" + title + "] already exists.");
        LocaleContextHolder.resetLocaleContext();
        assertThat(handler.handleBusinessException(error, request).getMsg())
            .isEqualTo(error.getMessage());
    }

    @Test
    void ambiguousDepartmentExamplesUseTheHierarchySeparatorInBothLanguages() {
        BusinessException error = AdminMessages.business("system.dept.pathAmbiguous", "QA", "QA");
        assertThat(error.getMessage()).endsWith("公司名/QA");
        LocaleContextHolder.setLocale(Locale.US);
        assertThat(handler.handleBusinessException(error, request).getMsg())
            .endsWith("Company/QA.");
    }

    @Test
    void numericArgumentsKeepAllDigitsAndTheOriginalCause() {
        LocaleContextHolder.setLocale(Locale.US);
        BaseException error = AdminMessages.failure(new IllegalStateException("provider"),
            "system.file.partSizeMismatch", 3, 1048576L, 1024L);
        R result = handler.handleBaseException(error, request);
        assertThat(result.getCode()).isEqualTo("system.file.partSizeMismatch");
        assertThat(result.getMsg())
            .isEqualTo("Part size mismatch: partNumber=3, expected=1048576, actual=1024");
        assertThat(error.getCause()).hasMessage("provider");
    }

    @Test
    void protocolWrappingKeepsStatusAndDoesNotTranslateUnmarkedText() {
        LocaleContextHolder.setLocale(Locale.US);
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenException error = AdminMessages.wrap(RefreshTokenException::unauthorized,
            AdminMessages.business("tenant.account.disabled"));
        R result = new RefreshTokenExceptionHandler().handle(error, request, response);
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(result.getCode()).isEqualTo("401");
        assertThat(result.getMsg()).isEqualTo("This tenant is disabled.");
        assertThat(error.getMessage()).isEqualTo("租户已被禁用");
        assertThat(handler
            .handleBadRequestException(new BadRequestException("auth.captcha.expired"), request)
            .getMsg())
            .isEqualTo("auth.captcha.expired");
        assertThat(
            handler.handleBaseException(new RateLimiterException("外部限流原因"), request).getMsg())
            .isEqualTo("外部限流原因");
        assertThat(handler
            .handleBaseException(new BaseException(AdminMessages.CAPTCHA_RATE_LIMIT), request)
            .getMsg())
            .isEqualTo("获取验证码操作太频繁，请稍后再试");
        assertThat(handler.handleBaseException(
            new RateLimiterException(AdminMessages.CAPTCHA_RATE_LIMIT), request).getMsg())
            .isEqualTo("Too many verification code requests. Try again later.");
    }

    @Test
    void rateLimitFallbackUsesALocalizedCodeAndMessage() {
        LocaleContextHolder.setLocale(Locale.US);
        R result = handler
            .handleBaseException(new RateLimiterException("服务器限流异常，请稍候再试"), request);
        assertThat(result.getCode()).isEqualTo("http.rateLimited");
        assertThat(result.getMsg()).isEqualTo("Too many requests. Please try again later.");
    }

    @Test
    void missingApplicationMessageFallsBackToTheLocalizedServerError() {
        LocaleContextHolder.setLocale(Locale.US);
        assertThat(AdminMessages.text("missing.application.message"))
            .isEqualTo("Server error. Please contact the administrator.");
    }
}

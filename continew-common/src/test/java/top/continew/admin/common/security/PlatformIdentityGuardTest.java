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

package top.continew.admin.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mockStatic;

import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * 平台账号判定与守卫测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class PlatformIdentityGuardTest {

    private final TenantExtensionProperties properties = new TenantExtensionProperties();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final RequestAttributes previous = RequestContextHolder.getRequestAttributes();

    @AfterEach
    void restoreRequest() {
        RequestContextHolder.setRequestAttributes(previous);
    }

    @Test
    void platformAccountShouldMatchDefaultTenantOnlyWhenTenantEnabled() {
        try (MockedStatic<TenantContextHolder> mode = mockStatic(TenantContextHolder.class)) {
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            assertThat(PlatformIdentityGuard.isPlatformAccount(new VerifiedAccount(1L, 0L),
                properties)).isTrue();
            assertThat(PlatformIdentityGuard.isPlatformAccount(new VerifiedAccount(1L, 7L),
                properties)).isFalse();
            assertThat(PlatformIdentityGuard.isPlatformAccount(new VerifiedAccount(1L, null),
                properties)).isFalse();

            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            assertThat(PlatformIdentityGuard.isPlatformAccount(new VerifiedAccount(1L, null),
                properties)).isTrue();
            assertThat(PlatformIdentityGuard.isPlatformAccount(new VerifiedAccount(1L, 0L),
                properties)).isFalse();
        }
    }

    @Test
    void requirePlatformAccountShouldTrustOnlyVerifiedRequestIdentity() {
        try (MockedStatic<TenantContextHolder> mode = mockStatic(TenantContextHolder.class);
            MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            springUtil.when(() -> SpringUtil.getBean(TenantExtensionProperties.class))
                .thenReturn(properties);
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(8L, 0L));
            assertThatCode(PlatformIdentityGuard::requirePlatformAccount)
                .doesNotThrowAnyException();

            request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(8L, 9L));
            assertThatThrownBy(PlatformIdentityGuard::requirePlatformAccount)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅平台账号可执行该操作");

            request.removeAttribute(VerifiedAccount.ATTRIBUTE);
            request.addHeader("X-Tenant-Id", "0");
            request.addHeader("X-Tenant-Code", "default");
            assertThatThrownBy(PlatformIdentityGuard::requirePlatformAccount)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅平台账号可执行该操作");
        }
    }

    @Test
    void requirePlatformAccountShouldRejectWhenNoRequestContext() {
        RequestContextHolder.setRequestAttributes(null);
        try (MockedStatic<TenantContextHolder> mode = mockStatic(TenantContextHolder.class);
            MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            springUtil.when(() -> SpringUtil.getBean(TenantExtensionProperties.class))
                .thenReturn(properties);
            assertThatThrownBy(PlatformIdentityGuard::requirePlatformAccount)
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("仅平台账号可执行该操作");
        }
    }
}

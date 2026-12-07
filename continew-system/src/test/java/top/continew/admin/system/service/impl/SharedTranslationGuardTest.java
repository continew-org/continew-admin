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

package top.continew.admin.system.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.admin.system.mapper.DictItemMapper;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.req.DictItemReq;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.starter.core.autoconfigure.application.ApplicationProperties;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * 共享译名的身份来源与原管理权限。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class SharedTranslationGuardTest {

    private final TenantExtensionProperties tenants = new TenantExtensionProperties();
    private final MockHttpServletRequest request = new MockHttpServletRequest();
    private final RequestAttributes previous = RequestContextHolder.getRequestAttributes();

    @AfterEach
    void restoreRequest() {
        RequestContextHolder.setRequestAttributes(previous);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Translated", " "})
    void sharedWritesRequireAPersonalPlatformIdentityBeforeEitherMapperIsUsed(String submitted) {
        MenuServiceImpl menus = new MenuServiceImpl(tenants);
        MenuMapper menuMapper = mock(MenuMapper.class);
        ReflectionTestUtils.setField(menus, "baseMapper", menuMapper);
        MenuReq menu = new MenuReq();
        menu.setTitleEn(submitted);
        DictItemServiceImpl items = new DictItemServiceImpl(mock(ApplicationProperties.class),
            mock(MessageSource.class), tenants, mock());
        DictItemMapper itemMapper = mock(DictItemMapper.class);
        ReflectionTestUtils.setField(items, "baseMapper", itemMapper);
        DictItemReq item = new DictItemReq();
        item.setLabelEn(submitted);
        try (MockedStatic<TenantContextHolder> mode = mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> permissions = mockStatic(StpUtil.class)) {
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
            // 非系统用户账号体系即使主键与租户都对得上平台账号，也不是平台账号
            for (VerifiedAccount identity : new VerifiedAccount[] {null,
                new VerifiedAccount("SYS_USER", 8L, 7L),
                new VerifiedAccount("MEMBER", 8L, tenants.getDefaultTenantId())}) {
                request.setAttribute(VerifiedAccount.ATTRIBUTE, identity);
                assertThatThrownBy(() -> menus.create(menu))
                    .isInstanceOf(NotPermissionException.class);
                assertThatThrownBy(() -> menus.update(menu, 1L))
                    .isInstanceOf(NotPermissionException.class);
                assertThatThrownBy(() -> items.create(item))
                    .isInstanceOf(NotPermissionException.class);
                assertThatThrownBy(() -> items.update(item, 1L))
                    .isInstanceOf(NotPermissionException.class);
            }
            permissions.verifyNoInteractions();
            verifyNoInteractions(menuMapper, itemMapper);
        }
    }

    @Test
    void verifiedPlatformAndSingleTenantEditorsStillNeedTheOriginalPermission() {
        String permission = "system:dictItem:update";
        tenants.setDefaultTenantId(42L);
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        try (MockedStatic<TenantContextHolder> mode = mockStatic(TenantContextHolder.class);
            MockedStatic<StpUtil> permissions = mockStatic(StpUtil.class)) {
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            request.setAttribute(VerifiedAccount.ATTRIBUTE,
                new VerifiedAccount("SYS_USER", 8L, 42L));
            SharedTranslationGuard.check("English", permission, tenants);
            permissions.verify(() -> StpUtil.checkPermission(permission));
            mode.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            request.setAttribute(VerifiedAccount.ATTRIBUTE,
                new VerifiedAccount("SYS_USER", 8L, null));
            SharedTranslationGuard.check("", "system:menu:create", tenants);
            permissions.verify(() -> StpUtil.checkPermission("system:menu:create"));
            permissions.when(() -> StpUtil.checkPermission(permission))
                .thenThrow(new NotPermissionException(permission, StpUtil.TYPE));
            assertThatThrownBy(() -> SharedTranslationGuard.check("", permission, tenants))
                .isInstanceOf(NotPermissionException.class);
        }
    }
}

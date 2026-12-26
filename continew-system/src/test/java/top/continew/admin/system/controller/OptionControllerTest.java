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

package top.continew.admin.system.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.security.PlatformIdentityGuard;
import top.continew.admin.system.model.query.OptionQuery;
import top.continew.admin.system.model.req.OptionReq;
import top.continew.admin.system.model.req.OptionValueResetReq;
import top.continew.admin.system.model.resp.OptionResp;
import top.continew.admin.system.service.OptionService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;

import java.util.List;

/**
 * 参数控制器测试。
 *
 * <p>覆盖列表按分类权限过滤、显式查询无权限分类与未知分类被拒绝，以及修改与重置入口
 * 在调用业务层前先校验平台账号并透传请求。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class OptionControllerTest {

    private OptionService optionService;
    private OptionController controller;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<PlatformIdentityGuard> guard;

    @BeforeEach
    void setUp() {
        optionService = mock(OptionService.class);
        controller = new OptionController(optionService);
        stpUtil = mockStatic(StpUtil.class);
        guard = mockStatic(PlatformIdentityGuard.class);
    }

    @AfterEach
    void tearDown() {
        guard.close();
        stpUtil.close();
    }

    @Test
    void listShouldReturnOnlyCategoriesCallerCanRead() {
        when(optionService.list(any())).thenReturn(List.of(option("SITE_TITLE", "SITE"),
            option("PASSWORD_MIN_LENGTH", "PASSWORD"), option("LOGIN_CAPTCHA_ENABLED", "LOGIN"),
            option("MAIL_HOST", "MAIL")));
        stpUtil.when(() -> StpUtil.hasPermission("system:siteConfig:get")).thenReturn(true);
        stpUtil.when(() -> StpUtil.hasPermission("system:securityConfig:get")).thenReturn(true);
        stpUtil.when(() -> StpUtil.hasPermission("system:loginConfig:get")).thenReturn(false);
        stpUtil.when(() -> StpUtil.hasPermission("system:mailConfig:get")).thenReturn(false);

        List<OptionResp> result = controller.list(new OptionQuery());

        assertThat(result).extracting(OptionResp::getCategory).containsExactly("SITE", "PASSWORD");
    }

    @Test
    void listShouldRejectExplicitCategoryWithoutReadPermission() {
        OptionQuery query = new OptionQuery();
        query.setCategory("MAIL");
        stpUtil.when(() -> StpUtil.hasPermission("system:siteConfig:get")).thenReturn(true);
        stpUtil.when(() -> StpUtil.hasPermission("system:securityConfig:get")).thenReturn(false);
        stpUtil.when(() -> StpUtil.hasPermission("system:loginConfig:get")).thenReturn(false);
        stpUtil.when(() -> StpUtil.hasPermission("system:mailConfig:get")).thenReturn(false);
        stpUtil.when(() -> StpUtil.checkPermission("system:mailConfig:get"))
            .thenThrow(new NotPermissionException("system:mailConfig:get", StpUtil.TYPE));

        assertThatThrownBy(() -> controller.list(query))
            .isInstanceOf(NotPermissionException.class);
        verifyNoInteractions(optionService);
    }

    @Test
    void listShouldRejectUnknownCategory() {
        OptionQuery query = new OptionQuery();
        query.setCategory("UNKNOWN");

        assertThatThrownBy(() -> controller.list(query)).isInstanceOf(BadRequestException.class)
            .hasMessageContaining("参数类别 [UNKNOWN] 不正确");
        verifyNoInteractions(optionService);
    }

    @Test
    void updateShouldStopBeforeServiceWhenPlatformAccountCheckFails() {
        guard.when(PlatformIdentityGuard::requirePlatformAccount)
            .thenThrow(new BusinessException("仅平台账号可执行该操作"));

        List<OptionReq> options = List.of(new OptionReq());
        assertThatThrownBy(() -> controller.update(options)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(optionService);
    }

    @Test
    void updateAndResetShouldDelegateAfterPlatformAccountCheck() {
        List<OptionReq> options = List.of(new OptionReq());
        OptionValueResetReq resetReq = new OptionValueResetReq();

        controller.update(options);
        controller.resetValue(resetReq);

        guard.verify(PlatformIdentityGuard::requirePlatformAccount, times(2));
        verify(optionService).update(options);
        verify(optionService).resetValue(resetReq);
    }

    private OptionResp option(String code, String category) {
        OptionResp resp = new OptionResp();
        resp.setCode(code);
        resp.setCategory(category);
        return resp;
    }
}

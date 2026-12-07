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

package top.continew.admin.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import top.continew.admin.auth.model.req.RefreshTokenReq;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.model.RefreshIssueResult;
import top.continew.starter.auth.refresh.token.service.RefreshAccessTokenIssuer;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.support.RefreshTokenCodec;

/**
 * logout Cookie 安全边界测试
 *
 * @author Charles7c
 * @since 4.2.0
 */
class SessionControllerTest {

    private RefreshTokenService refreshTokenService;
    private RefreshTokenCodec codec;
    private SessionController controller;

    @BeforeEach
    void setUp() {
        refreshTokenService = mock(RefreshTokenService.class);
        codec = mock(RefreshTokenCodec.class);
        controller =
            new SessionController(mock(RefreshAccessTokenIssuer.class), refreshTokenService,
                codec);
    }

    @Test
    void shouldClearMalformedCookieForTrustedRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenException malformed = RefreshTokenException.forbidden("Cookie 损坏");
        when(refreshTokenService.resolve(null, request)).thenThrow(malformed);

        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(1L);
            stpUtil.when(StpUtil::getTokenValue).thenReturn(null);

            assertThrows(RefreshTokenException.class,
                () -> controller.logout(null, request, response));
        }

        verify(refreshTokenService).validateCookieOrigin(request);
        verify(refreshTokenService).clearCookie(response);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "bearer")
    void shouldNotClearCookieForUntrustedRequest(String bearer) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        doThrow(RefreshTokenException.forbidden("请求来源不合法"))
            .when(refreshTokenService)
            .validateCookieOrigin(request);

        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(1L);
            stpUtil.when(StpUtil::getTokenValue).thenReturn(bearer);

            assertThrows(RefreshTokenException.class,
                () -> controller.logout(null, request, response));
        }

        verify(refreshTokenService, never()).resolve(any(), any());
        verify(refreshTokenService, never()).revokeCurrent(any(), any());
        verify(refreshTokenService, never()).clearCookie(response);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void malformedRefreshDoesNotPreventAnAuthenticatedBearerLogout(boolean duringGuard) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(refreshTokenService.resolve(null, request)).thenReturn("credential");
        RefreshTokenException malformed = RefreshTokenException.unauthorized("invalid");
        if (duringGuard) {
            doThrow(malformed).when(refreshTokenService).validateRequest("credential", request);
        } else {
            when(codec.parse("credential")).thenThrow(malformed);
        }
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("bearer");
            stp.when(StpUtil::getLoginIdDefaultNull).thenReturn(1L);
            assertEquals(1L, controller.logout(null, request, response));
            stp.verify(() -> StpUtil.logoutByTokenValue("bearer"));
        }
        InOrder order = inOrder(refreshTokenService);
        order.verify(refreshTokenService).validateCookieOrigin(request);
        order.verify(refreshTokenService).validateRequest("credential", request);
        order.verify(refreshTokenService).revokeCurrent("bearer", null);
        verify(refreshTokenService, never()).clearCookie(response);
    }

    @Test
    void malformedRefreshDoesNotPreventANonSysUserBearerLogout() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(refreshTokenService.resolve(null, request)).thenReturn("credential");
        doThrow(RefreshTokenException.unauthorized("invalid")).when(refreshTokenService)
            .validateRequest("credential", request);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("bearer");
            stp.when(StpUtil::getLoginIdDefaultNull).thenReturn("MEMBER-1");
            assertEquals("MEMBER-1", controller.logout(null, request, response));
            stp.verify(() -> StpUtil.logoutByTokenValue("bearer"));
        }
        verify(refreshTokenService).revokeCurrent("bearer", null);
    }

    @Test
    void malformedRefreshWithoutLoginIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(refreshTokenService.resolve(null, request)).thenReturn("credential");
        doThrow(RefreshTokenException.unauthorized("invalid")).when(refreshTokenService)
            .validateRequest("credential", request);
        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("bearer");
            stp.when(StpUtil::getLoginIdDefaultNull).thenReturn(null);
            assertThrows(RefreshTokenException.class,
                () -> controller.logout(null, request, response));
        }
        verify(refreshTokenService, never()).revokeCurrent(any(), any());
    }

    @Test
    void shouldKeepCookieWhenSessionRevocationFails() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(refreshTokenService.resolve(null, request)).thenReturn("session.secret");
        doThrow(new IllegalStateException("Redis unavailable"))
            .when(refreshTokenService)
            .revokeCurrent("access-token", "session.secret");

        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(1L);
            stpUtil.when(StpUtil::getTokenValue).thenReturn("access-token");
            stpUtil
                .when(() -> StpUtil.getExtra("access-token", AuthSessionConstants.SESSION_ID_CLAIM))
                .thenReturn("session");
            when(codec.parse("session.secret"))
                .thenReturn(new RefreshTokenCodec.ParsedToken("session.secret", "session", "test"));

            assertThrows(IllegalStateException.class,
                () -> controller.logout(null, request, response));
        }

        verify(refreshTokenService, never()).clearCookie(response);
    }

    @ParameterizedTest
    @ValueSource(strings = {"cookie", "body"})
    void shouldRotateOnlyAfterSourceAndRateChecks(String mode) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenReq req = new RefreshTokenReq();
        boolean browser = "cookie".equals(mode);
        req.setExpectedSessionId(browser ? "current" : null);
        req.setRefreshToken(browser ? null : "body-credential");
        when(refreshTokenService.resolve(req.getRefreshToken(), request)).thenReturn("credential");
        when(codec.parse("credential"))
            .thenReturn(new RefreshTokenCodec.ParsedToken("credential", "current", "test"));
        RefreshIssueResult result = new RefreshIssueResult();
        result.setAccessToken("renewed");
        when(refreshTokenService.rotate(eq("credential"), eq(response), any())).thenReturn(result);

        assertEquals("renewed", controller.refresh(req, request, response).getAccessToken());
        InOrder order = inOrder(refreshTokenService, codec);
        order.verify(refreshTokenService).resolve(req.getRefreshToken(), request);
        order.verify(refreshTokenService).checkRequestRateLimit(request);
        order.verify(refreshTokenService).validateRequest("credential", request);
        if (browser) {
            order.verify(codec).parse("credential");
        }
        order.verify(refreshTokenService).rotate(eq("credential"), eq(response), any());
    }

    @Test
    void shouldRefuseAnOutdatedRefreshPreconditionWithoutChangingTheSession() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenReq req = new RefreshTokenReq();
        req.setExpectedSessionId("previous");
        when(refreshTokenService.resolve(null, request)).thenReturn("credential");
        when(codec.parse("credential"))
            .thenReturn(new RefreshTokenCodec.ParsedToken("credential", "current", "test"));

        RefreshTokenException failure = assertThrows(RefreshTokenException.class,
            () -> controller.refresh(req, request, response));
        assertEquals(HttpStatus.UNAUTHORIZED, failure.getStatus());
        verify(refreshTokenService).validateRequest("credential", request);
        verify(refreshTokenService, never()).rotate(any(), any(), any());
        verify(refreshTokenService, never()).revokeCurrent(any(), any());
        verify(refreshTokenService, never()).clearCookie(response);
    }

    @Test
    void logoutOfNonSysUserAccountReturnsCompositeLoginId() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("bearer");
            stp.when(StpUtil::getLoginIdDefaultNull).thenReturn("MEMBER-1");
            // 返回数字 ID 会让操作日志把会员 1 记成系统用户 1
            assertEquals("MEMBER-1", controller.logout(null, request, response));
            stp.verify(() -> StpUtil.logoutByTokenValue("bearer"));
        }
        verify(refreshTokenService).revokeCurrent("bearer", null);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"previous", "current"})
    void shouldOnlyRevokeTheAddressedSession(String accessSession) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();
        when(refreshTokenService.resolve(null, request)).thenReturn("credential");
        when(codec.parse("credential"))
            .thenReturn(new RefreshTokenCodec.ParsedToken("credential", "current", "test"));

        try (MockedStatic<StpUtil> stp = mockStatic(StpUtil.class)) {
            stp.when(StpUtil::getTokenValue).thenReturn("bearer");
            stp.when(StpUtil::getLoginIdDefaultNull).thenReturn(1L);
            stp.when(() -> StpUtil.getExtra("bearer", AuthSessionConstants.SESSION_ID_CLAIM))
                .thenReturn(accessSession);
            assertEquals(1L, controller.logout(null, request, response));
            stp.verify(() -> StpUtil.logoutByTokenValue("bearer"));
        }
        InOrder order = inOrder(refreshTokenService);
        order.verify(refreshTokenService).validateCookieOrigin(request);
        order.verify(refreshTokenService).validateRequest("credential", request);
        if ("current".equals(accessSession)) {
            order.verify(refreshTokenService).revokeCurrent("bearer", "credential");
            order.verify(refreshTokenService).clearCookie(response);
        } else {
            order.verify(refreshTokenService).revokeCurrent("bearer", null);
            verify(refreshTokenService, never()).clearCookie(response);
        }
    }
}

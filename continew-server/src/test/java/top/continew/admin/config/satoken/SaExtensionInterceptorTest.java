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

package top.continew.admin.config.satoken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.exception.NotRoleException;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.servlet.model.SaRequestForServlet;
import cn.dev33.satoken.servlet.model.SaResponseForServlet;
import cn.dev33.satoken.servlet.model.SaStorageForServlet;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.exception.PasswordExpiredException;
import top.continew.admin.config.i18n.AdminLocaleResolver;
import top.continew.admin.system.service.UserLocalePreferenceService;
import top.continew.admin.system.service.UserLocalePreferenceService.Account;
import top.continew.starter.auth.refresh.token.api.AccessSessionValidator;
import top.continew.starter.auth.refresh.token.enums.LogoutReasonEnum;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * SaExtensionInterceptor 线程本地清理测试（短路路径与异常路径）。
 *
 * <p>preHandle 返回 false 时 afterCompletion 不再回调，若不在短路前清除
 * UserContext 线程本地，池化线程会残留上一请求的上下文被下一请求复用。preHandle 抛异常
 * 时同理（Spring 只对已通过的拦截器回调 afterCompletion）。断言方式是清理后再次读取上下文：
 * 若已清除则重新走 {@link StpUtil#getSession()}（调用 2 次），未清除则命中线程本地（仅 1 次）。</p>
 *
 * @author luoqiz
 * @author Charles7c
 * @since 4.2.0
 */
class SaExtensionInterceptorTest {

    private AccessSessionValidator accessSessionValidator;
    private SessionActivityService sessionActivityService;
    private ClientPolicyCache clientPolicyCache;
    private SaExtensionInterceptor interceptor;
    private final UserLocalePreferenceService preferences = mock(UserLocalePreferenceService.class);
    private final ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<SaRouter> saRouter;
    private UserContext cachedContext;

    @BeforeEach
    void setUp() {
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messages.setFallbackToSystemLocale(false);
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        accessSessionValidator = mock(AccessSessionValidator.class);
        sessionActivityService = mock(SessionActivityService.class);
        clientPolicyCache = mock(ClientPolicyCache.class);
        when(clientPolicyCache.get(any()))
            .thenReturn(ClientPolicyCache.ClientPolicy.DEFAULT);
        LoginPasswordProperties passwordProperties = new LoginPasswordProperties();
        passwordProperties.setExcludes(new String[] {"/user/profile/password", "/auth/user/info"});
        interceptor = new SaExtensionInterceptor(handle -> {
        }, accessSessionValidator, sessionActivityService, clientPolicyCache, passwordProperties,
            preferences, messages);
        // 路由匹配策略由 sa-token 的 Spring 集成注入，纯单元测试需要自己给出结果
        saRouter = mockStatic(SaRouter.class);
        saRouter.when(() -> SaRouter.isMatchCurrURI(any(String[].class))).thenReturn(false);
        stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        stpUtil.when(StpUtil::getTokenValue).thenReturn("access-token");
        cachedContext = new UserContext();
        SaSession saSession = mock(SaSession.class);
        when(saSession.getModel(SaSession.USER, UserContext.class)).thenReturn(cachedContext);
        stpUtil.when(StpUtil::getSession).thenReturn(saSession);
    }

    @AfterEach
    void tearDown() {
        saRouter.close();
        stpUtil.close();
        UserContextHolder.clearContext();
        SaManager.setSaTokenContext(null);
    }

    @Test
    void shouldClearThreadLocalBefore401ShortCircuit() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn("已强制下线");
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
                MockHttpServletRequest request = this.request("/system/user");
                MockHttpServletResponse response = new MockHttpServletResponse();

                boolean flag = interceptor.preHandle(request, response, new Object());

                assertFalse(flag);
                assertEquals(401, response.getStatus());
                verifyNoInteractions(preferences);
                assertTrue(response.getContentAsString().contains("已强制下线"));
                // preHandle 内已写入过一次上下文（getContext），短路后必须清除；若残留，
                // 第二次读取会命中线程本地（getSession 仅 1 次），清除后为 2 次。
                UserContextHolder.getContext();
                stpUtil.verify(StpUtil::getSession, times(2));
            }
        }
    }

    @Test
    void knownRevocationUsesTheRequestLanguageWithoutReadingAnAccount() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token"))
            .thenReturn(LogoutReasonEnum.KICKOUT.getMessage());
        MockHttpServletRequest request = request("/system/user");
        request.addHeader("Accept-Language", "en-US");
        MockHttpServletResponse response = new MockHttpServletResponse();
        LocaleContext previous = LocaleContextHolder.getLocaleContext();
        try (MockedStatic<SpringUtil> spring = mockStatic(SpringUtil.class)) {
            spring.when(() -> SpringUtil.getBean(ObjectMapper.class)).thenReturn(new JsonMapper());
            AdminLocaleResolver resolver = new AdminLocaleResolver();
            LocaleContextHolder.setLocaleContext(() -> resolver.resolveLocale(request));
            assertFalse(interceptor.preHandle(request, response, new Object()));
            assertEquals(401, response.getStatus());
            assertEquals("An administrator signed you out. Please sign in again.",
                new JsonMapper().readTree(response.getContentAsString()).get("msg").asString());
            verifyNoInteractions(preferences);
        } finally {
            LocaleContextHolder.setLocaleContext(previous);
        }
    }

    @Test
    void shouldClearThreadLocalBefore403ShortCircuit() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
                tenantHolder.when(TenantContextHolder::getTenantId).thenReturn(2L);
                stpUtil.when(() -> StpUtil.getExtra("access-token", "tenantId")).thenReturn(1L);
                MockHttpServletRequest request = this.request("/system/user");
                MockHttpServletResponse response = new MockHttpServletResponse();

                boolean flag = interceptor.preHandle(request, response, new Object());

                assertFalse(flag);
                assertEquals(403, response.getStatus());
                verifyNoInteractions(preferences);
                UserContextHolder.getContext();
                stpUtil.verify(StpUtil::getSession, times(2));
            }
        }
    }

    @Test
    void shouldClearThreadLocalWhenPreHandleThrows() {
        UserContext residualContext = new UserContext();
        residualContext.setId(2L);
        LoginPasswordProperties passwordProperties = new LoginPasswordProperties();
        SaExtensionInterceptor throwingInterceptor = new SaExtensionInterceptor(handle -> {
            // 认证函数已把上下文写入线程本地，随后抛异常中断请求（密码过期拦截即此形态）
            UserContextHolder.setContext(residualContext, false);
            throw new NotLoginException("sys", "未提供有效 token", NotLoginException.NOT_TOKEN);
        }, accessSessionValidator, sessionActivityService, clientPolicyCache, passwordProperties,
            preferences, messages);
        MockHttpServletRequest request = this.request("/system/user");
        MockHttpServletResponse response = new MockHttpServletResponse();
        // assertThrows 的 lambda 内只保留可能抛异常的被测调用，参数对象提前构造
        Object handler = new Object();

        assertThrows(NotLoginException.class,
            () -> throwingInterceptor.preHandle(request, response, handler));

        // 异常路径不触发 afterCompletion，清除发生在 preHandle 抛出前：
        // 再读取会回源会话（getSession 调用 1 次），读不到残留的用户 2 上下文
        assertNotSame(residualContext, UserContextHolder.getContext());
        stpUtil.verify(StpUtil::getSession, times(1));
    }

    @Test
    void shouldClearThreadLocalInAfterCompletionOnNormalPath() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
                MockHttpServletRequest request = this.request("/system/user");
                MockHttpServletResponse response = new MockHttpServletResponse();

                boolean flag = interceptor.preHandle(request, response, new Object());
                interceptor.afterCompletion(request, response, new Object(), null);

                assertTrue(flag);
                UserContextHolder.getContext();
                stpUtil.verify(StpUtil::getSession, times(2));
            }
        }
    }

    @Test
    void shouldRejectWhenIdleExpiredOnBusinessPath() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        when(sessionActivityService.isIdleExpired(any(), anyLong())).thenReturn(true);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
                MockHttpServletResponse response = new MockHttpServletResponse();

                boolean flag = interceptor.preHandle(this.request("/system/user"), response,
                    new Object());

                assertFalse(flag);
                assertEquals(401, response.getStatus());
            }
        }
    }

    @Test
    void shouldAllowSelfServicePathWhenIdleExpired() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        // 已配置闲置失效，才会进入放行路径匹配
        when(clientPolicyCache.get(any())).thenReturn(new ClientPolicyCache.ClientPolicy(3600L,
            2_592_000L));
        saRouter.when(() -> SaRouter.isMatchCurrURI(any(String[].class))).thenReturn(true);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
                MockHttpServletResponse response = new MockHttpServletResponse();

                // 密码过期放行的改密路径：即使已闲置也不能拦，否则用户只能重新登录才能改密
                boolean flag = interceptor.preHandle(this
                    .request("/user/profile/password"), response, new Object());

                assertTrue(flag);
                // 短路求值：自助路径不查闲置，但活跃时间仍要记录
                verify(sessionActivityService, never()).isIdleExpired(any(), anyLong());
                verify(sessionActivityService).touch(any(), any());
            }
        }
    }

    @Test
    void shouldSkipSelfServiceMatchWhenIdleDisabled() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
                MockHttpServletResponse response = new MockHttpServletResponse();

                boolean flag = interceptor.preHandle(this.request("/user/profile/password"),
                    response, new Object());

                assertTrue(flag);
                // 未配置闲置失效时直接短路，不做放行路径匹配（setUp 默认策略 idle=0）
                saRouter.verify(() -> SaRouter.isMatchCurrURI(any(String[].class)), never());
            }
        }
    }

    @Test
    void shouldPreferClientIdFromTokenClaim() throws Exception {
        when(accessSessionValidator.getInvalidReason("access-token")).thenReturn(null);
        // 用户级 SaSession 里的客户端是 A 端（会被同账号的其它登录覆盖），令牌声明才是本端
        cachedContext.setClientId("client-a");
        stpUtil.when(() -> StpUtil.getExtra("access-token", "clientId")).thenReturn("client-b");
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class)) {
            springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class))
                .thenReturn(new JsonMapper());
            try (MockedStatic<TenantContextHolder> tenantHolder = mockStatic(
                TenantContextHolder.class)) {
                tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);

                boolean flag = interceptor.preHandle(this.request("/system/user"),
                    new MockHttpServletResponse(), new Object());

                assertTrue(flag);
                // 闲置策略与活跃时间都必须按令牌所属客户端取
                verify(clientPolicyCache).get("client-b");
                verify(sessionActivityService).touch(any(), eq("client-b"));
            }
        }
    }

    @Test
    void bindsTokenAccountAndTenantRatherThanSharedSessionProfile() throws Exception {
        cachedContext.setTenantId(19L);
        stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn("8");
        stpUtil.when(() -> StpUtil.getExtra("access-token", "tenantId")).thenReturn(7L);
        Account account = new Account(8L, 7L);
        when(preferences.find(account)).thenReturn(Locale.US);
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            tenant.when(TenantContextHolder::getTenantId).thenReturn(7L);
            MockHttpServletRequest request = request("/auth/user/info");
            assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
            assertEquals(account,
                request.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
            assertEquals(Locale.US, new AdminLocaleResolver().resolveLocale(request));
            verify(preferences).find(account);
        }
    }

    @Test
    void tenantModeRequiresAnIdentifiedTenantBeforeBindingPreferences() throws Exception {
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class);
            MockedStatic<SpringUtil> spring = mockStatic(SpringUtil.class)) {
            tenant.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
            spring.when(() -> SpringUtil.getBean(ObjectMapper.class)).thenReturn(new JsonMapper());
            MockHttpServletRequest request = request("/auth/user/info");
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(request, response, new Object()));
            assertEquals(403, response.getStatus());
            assertNull(request.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
            verifyNoInteractions(preferences);
        }
    }

    @Test
    void explicitOverridesSkipPreferenceReadsButKeepTheVerifiedWriter() throws Exception {
        stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(8L);
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
            MockHttpServletRequest request = request("/user/profile/locale");
            request.setParameter("locale", "fr");
            assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
            assertEquals(new Account(8L, null),
                request.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
            verifyNoInteractions(preferences);
        }
    }

    @Test
    void anonymousSignedAndSessionManagementRequestsDoNotAcquireALocaleIdentity() throws Exception {
        for (String uri : new String[] {"/auth/login", "/auth/refresh", "/auth/logout"}) {
            MockHttpServletRequest request = request(uri);
            assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
            assertNull(request.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
        }
        MockHttpServletRequest signed = request("/user/profile/locale");
        signed.setParameter("sign", "signature");
        assertTrue(interceptor.preHandle(signed, new MockHttpServletResponse(), new Object()));
        assertNull(signed.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
        stpUtil.when(StpUtil::isLogin).thenReturn(false);
        MockHttpServletRequest anonymous = request("/system/common/dict/option/site");
        assertTrue(interceptor.preHandle(anonymous, new MockHttpServletResponse(), new Object()));
        assertNull(anonymous.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
        verifyNoInteractions(preferences, accessSessionValidator);
    }

    @Test
    void earlyRejectionsUseTheRequestLanguageWithoutReadingOrRefreshingTheSession() {
        stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(8L);
        for (RuntimeException reason : new RuntimeException[] {new PasswordExpiredException(),
            new NotPermissionException("system:menu:update", StpUtil.TYPE),
            new NotRoleException("role", StpUtil.TYPE)}) {
            SaExtensionInterceptor denied = new SaExtensionInterceptor(handle -> {
                throw reason;
            }, accessSessionValidator, sessionActivityService, clientPolicyCache,
                new LoginPasswordProperties(), preferences, messages);
            MockHttpServletRequest request = request("/user/profile/locale");
            request.addHeader("Accept-Language", "en-US");
            MockHttpServletResponse response = new MockHttpServletResponse();
            Object handler = new Object();
            assertSame(reason, assertThrows(reason.getClass(),
                () -> denied.preHandle(request, response, handler)));
            assertNull(request.getAttribute(AdminLocaleResolver.PREFERENCE_ATTRIBUTE));
            assertNull(request.getAttribute(UserLocalePreferenceService.ACCOUNT_ATTRIBUTE));
            assertEquals(Locale.US, new AdminLocaleResolver().resolveLocale(request));
        }
        verifyNoInteractions(preferences, sessionActivityService, clientPolicyCache,
            accessSessionValidator);
    }

    private MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(uri);
        request.setScheme("https");
        request.setServerName("admin.example");
        request.setServerPort(443);
        request.setRemoteAddr("127.0.0.1");
        SaManager.getSaTokenContext()
            .setContext(new SaRequestForServlet(request), new SaResponseForServlet(
                new MockHttpServletResponse()), new SaStorageForServlet(request));
        return request;
    }
}

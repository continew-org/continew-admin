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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.exception.RequestPathInvalidException;
import cn.dev33.satoken.servlet.model.SaRequestForServlet;
import cn.dev33.satoken.servlet.model.SaResponseForServlet;
import cn.dev33.satoken.servlet.model.SaStorageForServlet;
import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.spring.pathmatch.SaPathMatcherHolder;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.strategy.SaFirewallStrategy;
import cn.dev33.satoken.strategy.SaStrategy;
import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.support.ClientIpResolver;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.admin.auth.support.ClientPolicyCache.ClientBoundary;
import top.continew.admin.auth.support.IpRange;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.auth.refresh.token.api.AccessSessionValidator;
import top.continew.starter.auth.refresh.token.autoconfigure.RefreshTokenProperties;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * SaExtensionInterceptor 客户端访问边界单元测试：clientId 声明来源、请求头绑定、路径规则与来源 IP。
 *
 * <p>路径匹配使用真实的 {@code SaRouter}（Ant 风格匹配器与 Sa-Token 的 Spring 集成一致），
 * 只模拟令牌与会话读取。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
class SaExtensionInterceptorClientBoundaryTest {

    private static final String TOKEN = "access-token";

    private ClientPolicyCache clientPolicyCache;
    private SessionActivityService sessionActivityService;
    private RefreshTokenProperties refreshTokenProperties;
    private SaExtensionInterceptor interceptor;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<SpringUtil> springUtil;
    private MockedStatic<TenantContextHolder> tenantHolder;
    private Object previousRouteMatcher;

    @BeforeEach
    void setUp() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/messages");
        messages.setDefaultEncoding(StandardCharsets.UTF_8.name());
        messages.setFallbackToSystemLocale(false);
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        // Sa-Token 的 Spring 集成把路由匹配器设为 AntPathMatcher，纯单元测试需要自己注入
        previousRouteMatcher = SaStrategy.instance.routeMatcher;
        SaStrategy.instance.routeMatcher = (pattern, path) -> SaPathMatcherHolder
            .getPathMatcher()
            .match(pattern, path);
        AccessSessionValidator accessSessionValidator = mock(AccessSessionValidator.class);
        sessionActivityService = mock(SessionActivityService.class);
        clientPolicyCache = mock(ClientPolicyCache.class);
        when(clientPolicyCache.get(any())).thenReturn(ClientPolicyCache.ClientPolicy.DEFAULT);
        when(clientPolicyCache.getBoundary(any())).thenReturn(ClientBoundary.DEFAULT);
        refreshTokenProperties = new RefreshTokenProperties();
        interceptor = new SaExtensionInterceptor(handle -> {
        }, accessSessionValidator, sessionActivityService, clientPolicyCache,
            new ClientIpResolver(refreshTokenProperties), new LoginPasswordProperties(),
            messages);
        stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::isLogin).thenReturn(true);
        stpUtil.when(StpUtil::getTokenValue).thenReturn(TOKEN);
        stpUtil.when(() -> StpUtil.getExtra(TOKEN, "clientId")).thenReturn("web");
        SaSession saSession = mock(SaSession.class);
        when(saSession.getModel(SaSession.USER, UserContext.class)).thenReturn(new UserContext());
        stpUtil.when(StpUtil::getSession).thenReturn(saSession);
        springUtil = mockStatic(SpringUtil.class);
        springUtil.when(() -> SpringUtil.getBean(ObjectMapper.class)).thenReturn(new JsonMapper());
        tenantHolder = mockStatic(TenantContextHolder.class);
        tenantHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
    }

    @AfterEach
    void tearDown() {
        tenantHolder.close();
        springUtil.close();
        stpUtil.close();
        SaStrategy.instance.routeMatcher =
            (cn.dev33.satoken.fun.strategy.SaRouteMatchFunction) previousRouteMatcher;
        UserContextHolder.clearContext();
        SaManager.setSaTokenContext(null);
    }

    @Test
    void shouldRejectTokenWithoutClientClaimWithoutFallingBackToSharedSession() throws Exception {
        stpUtil.when(() -> StpUtil.getExtra(TOKEN, "clientId")).thenReturn(null);
        // 账号级 SaSession 里残留的是另一端的客户端 ID，不能用来授权
        UserContext shared = new UserContext();
        shared.setClientId("admin");
        SaSession saSession = mock(SaSession.class);
        when(saSession.getModel(SaSession.USER, UserContext.class)).thenReturn(shared);
        stpUtil.when(StpUtil::getSession).thenReturn(saSession);

        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean flag = interceptor.preHandle(request("/system/user"), response, new Object());

        assertFalse(flag);
        assertEquals(401, response.getStatus());
        verify(sessionActivityService, never()).touch(any(), any());
    }

    @Test
    void shouldRejectBlankClientClaim() throws Exception {
        stpUtil.when(() -> StpUtil.getExtra(TOKEN, "clientId")).thenReturn(" ");

        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(request("/system/user"), response, new Object()));
        assertEquals(401, response.getStatus());
    }

    @Test
    void shouldNotCheckHeaderWhenStrictBindingIsOff() throws Exception {
        MockHttpServletRequest request = request("/system/user");
        request.addHeader("X-Client-Id", "someone-else");

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
    }

    @Test
    void shouldAcceptMatchingHeaderWhenStrictBindingIsOn() throws Exception {
        boundary(new ClientBoundary(List.of(), List.of(), null, true));
        MockHttpServletRequest request = request("/system/user");
        request.addHeader("X-Client-Id", "web");

        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
    }

    @Test
    void shouldRejectMissingOrMismatchedHeaderWhenStrictBindingIsOn() throws Exception {
        boundary(new ClientBoundary(List.of(), List.of(), null, true));
        MockHttpServletRequest missing = request("/system/user");
        MockHttpServletRequest mismatched = request("/system/user");
        mismatched.addHeader("X-Client-Id", "admin");

        for (MockHttpServletRequest request : List.of(missing, mismatched)) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(request, response, new Object()));
            assertEquals(401, response.getStatus());
        }
        verify(sessionActivityService, never()).touch(any(), any());
    }

    @Test
    void shouldLookUpBoundaryByTokenClaim() throws Exception {
        interceptor.preHandle(request("/system/user"), new MockHttpServletResponse(),
            new Object());

        verify(clientPolicyCache).getBoundary("web");
    }

    @Test
    void shouldRejectDeniedPathWith403() throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));

        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean flag = interceptor.preHandle(request("/system/user"), response, new Object());

        assertFalse(flag);
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("403"));
        verify(sessionActivityService, never()).touch(any(), any());
    }

    @Test
    void shouldRejectPathOutsideAccessListAndAllowInsideIt() throws Exception {
        boundary(paths(List.of("/auth/**", "/system/dict/**"), List.of()));

        assertEquals(403, status("/system/user"));
        assertEquals(403, status("/other"));
        assertEquals(200, status("/system/dict/item"));
        assertEquals(200, status("/auth/user/info"));
    }

    @Test
    void shouldLetDenyOverrideAccess() throws Exception {
        boundary(paths(List.of("/system/**"), List.of("/system/user/**")));

        assertEquals(200, status("/system/dict"));
        assertEquals(403, status("/system/user/1"));
    }

    @Test
    void shouldNotMatchSiblingPrefixOfDeniedTree() throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));

        assertEquals(200, status("/systemx/user"));
        assertEquals(200, status("/other/system/user"));
        assertEquals(403, status("/system"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/system/../system/user", "//system/user", "/system//user",
        "/system/user/", "/system/user;jsessionid=x", "/system;a=b/user", "/./system/user",
        "/%2Fsystem/user", "/%2Fsystem%2Fuser", "/%2fsystem/user", "/%73ystem/user",
        "/system/%2e%2e/system/user", "/a/../system/user", "/system/%75ser"})
    void shouldNotBypassDeniedPathWithPathVariants(String uri) throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));

        assertEquals(403, status(uri), uri);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/system/../system/user", "//system/user", "/system/user/",
        "/system/user;jsessionid=x", "/%2Fsystem/user", "/%73ystem/user"})
    void shouldNotBypassAccessListWithPathVariantsOutsideIt(String uri) throws Exception {
        // 变形路径规范化后仍位于允许范围之外，不能因为原始字符串形态特殊而放行
        boundary(paths(List.of("/auth/**"), List.of()));

        assertEquals(403, status(uri), uri);
    }

    @Test
    void shouldRejectMalformedPercentEncodingWhenPathRulesExist() throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));

        assertEquals(403, status("/other/%zz"));
    }

    @Test
    void shouldIgnoreMalformedPathWhenNoPathRulesExist() throws Exception {
        assertEquals(200, status("/other/%zz"));
    }

    @Test
    void shouldHonorContextPathWhenMatching() throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));
        MockHttpServletRequest request = request("/admin-api/system/user");
        request.setContextPath("/admin-api");

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void shouldNotApplyBoundaryToAuthEndpoints() throws Exception {
        boundary(new ClientBoundary(List.of("/none/**"), List.of("/auth/**"), List.of(), true));

        for (String uri : List.of("/auth/login", "/auth/refresh", "/auth/logout")) {
            assertEquals(200, status(uri), uri);
        }
    }

    @Test
    void shouldAllowIpInsideWhitelistAndRejectOutside() throws Exception {
        boundary(ips("203.0.113.0/24", "2001:db8::/32"));

        assertEquals(200, statusFrom("203.0.113.5"));
        assertEquals(200, statusFrom("2001:db8::7"));
        assertEquals(200, statusFrom("0:0:0:0:0:ffff:cb00:7105"));
        assertEquals(403, statusFrom("198.51.100.1"));
        assertEquals(403, statusFrom("2001:db9::1"));
    }

    @Test
    void shouldRejectEveryIpWhenWhitelistHasNoValidEntry() throws Exception {
        boundary(new ClientBoundary(List.of(), List.of(), List.of(), false));

        assertEquals(403, statusFrom("203.0.113.5"));
    }

    @Test
    void shouldUseForwardedForOnlyBehindTrustedProxy() throws Exception {
        boundary(ips("203.0.113.0/24"));
        refreshTokenProperties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        refreshTokenProperties.setTrustedProxyHops(1);

        assertEquals(200, statusFrom("10.0.0.1", "203.0.113.5"));
        // 可信代理只追加到最右侧，左侧是客户端伪造的值
        assertEquals(403, statusFrom("10.0.0.1", "203.0.113.5, 198.51.100.9"));
        assertEquals(403, statusFrom("10.0.0.1", "unknown"));
    }

    @Test
    void shouldIgnoreForgedForwardedForFromUntrustedPeer() throws Exception {
        boundary(ips("203.0.113.0/24"));
        refreshTokenProperties.setTrustedProxyAddresses(List.of("10.0.0.1"));
        refreshTokenProperties.setTrustedProxyHops(1);

        assertEquals(403, statusFrom("198.51.100.1", "203.0.113.5"));
    }

    @Test
    void shouldIgnoreForwardedForWhenNoProxyIsConfigured() throws Exception {
        boundary(ips("203.0.113.0/24"));

        assertEquals(403, statusFrom("198.51.100.1", "203.0.113.5"));
        assertEquals(200, statusFrom("203.0.113.5", "198.51.100.1"));
    }

    @Test
    void shouldCheckBoundaryInOrderBindingPathThenIp() throws Exception {
        boundary(new ClientBoundary(List.of(), List.of("/system/**"), List.of(IpRange.parse(
            "203.0.113.0/24")), true));
        MockHttpServletRequest request = request("/system/user");
        request.setRemoteAddr("198.51.100.1");

        MockHttpServletResponse response = new MockHttpServletResponse();
        interceptor.preHandle(request, response, new Object());
        assertEquals(401, response.getStatus());

        request.addHeader("X-Client-Id", "web");
        response = new MockHttpServletResponse();
        interceptor.preHandle(request, response, new Object());
        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("接口"));
    }

    @Test
    void shouldClearUserContextBeforeBoundaryShortCircuit() throws Exception {
        boundary(paths(List.of(), List.of("/system/**")));
        // 上下文归属当前登录：未清除时 getContext 会直接返回线程本地缓存，不再回源
        UserContext owner = new UserContext();
        owner.setId(1L);
        SaSession session = mock(SaSession.class);
        when(session.getModel(SaSession.USER, UserContext.class)).thenReturn(owner);
        stpUtil.when(StpUtil::getSession).thenReturn(session);
        stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn("1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        interceptor.preHandle(request("/system/user"), response, new Object());

        assertEquals(403, response.getStatus());
        stpUtil.verify(StpUtil::getSession, org.mockito.Mockito.times(1));
        // 短路后 afterCompletion 不再回调：残留的线程本地会被池化线程上的下一请求复用
        UserContextHolder.getContext();
        stpUtil.verify(StpUtil::getSession, org.mockito.Mockito.times(2));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/system/../system/user", "//system/user", "/system/user;a=b",
        "/%2e%2e/system", "/system\\user", "/system/user%00", "/system%3Buser"})
    void saTokenFirewallRejectsTraversalAndAmbiguousForms(String uri) {
        MockHttpServletRequest request = request(uri);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThrows(RequestPathInvalidException.class, () -> SaFirewallStrategy.instance.check
            .execute(new SaRequestForServlet(request), new SaResponseForServlet(response), null));
    }

    private ClientBoundary paths(List<String> access, List<String> deny) {
        return new ClientBoundary(access, deny, null, false);
    }

    private ClientBoundary ips(String... ranges) {
        return new ClientBoundary(List.of(), List.of(), java.util.Arrays.stream(ranges)
            .map(IpRange::parse)
            .toList(), false);
    }

    private void boundary(ClientBoundary boundary) {
        when(clientPolicyCache.getBoundary("web")).thenReturn(boundary);
    }

    private int status(String uri) throws Exception {
        return statusOf(request(uri));
    }

    private int statusFrom(String remoteAddr) throws Exception {
        return statusFrom(remoteAddr, null);
    }

    private int statusFrom(String remoteAddr, String forwardedFor) throws Exception {
        MockHttpServletRequest request = request("/system/user");
        request.setRemoteAddr(remoteAddr);
        if (forwardedFor != null) {
            request.addHeader("X-Forwarded-For", forwardedFor);
        }
        return statusOf(request);
    }

    private int statusOf(MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean flag = interceptor.preHandle(request, response, new Object());
        return flag ? 200 : response.getStatus();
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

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import com.jayway.jsonpath.JsonPath;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.OrderUtils;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.config.RsaProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.it.auth.MemberAccountFixture.MemberAccountProvider;
import top.continew.admin.it.auth.MemberAccountFixture.MemberProbeController;
import top.continew.admin.it.auth.MemberAccountFixture.MemberStore;
import top.continew.starter.auth.refresh.token.model.SessionView;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.cache.redisson.util.RedisUtils;

import jakarta.servlet.Filter;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 多账号体系集成测试。
 *
 * <p>用假的 {@code MEMBER} 账号体系（见 {@link MemberAccountFixture}）走真实的登录、鉴权、刷新与会话
 * 管理链路，证明同一套后端服务 {@code sys_user} 与另一张主键相同的用户表时互不串线：
 * 登录标识、并发策略、批量撤销、刷新路由、请求上下文、登录处理器选择与存量键格式。
 * 会员与系统用户 1 的主键相同，是这组用例的前提。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class MultiAccountIntegrationTest extends BaseIntegrationTest {

    private static final String TENANT_ID = "0";
    private static final String SYS_CLIENT = "it-sys-client";
    private static final String MEMBER_CLIENT = "it-member-client";
    private static final String ADMIN_PASSWORD = "admin123";
    private static final AtomicInteger CAPTCHA_SEQ = new AtomicInteger();

    @Autowired
    private WebApplicationContext webApplicationContext;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionQueryService sessionQueryService;

    @Autowired
    private SessionInvalidationService sessionInvalidationService;

    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private MemberProbeController memberProbeController;

    @Autowired
    private MemberStore memberStore;

    @Autowired
    private MemberAccountProvider memberAccountProvider;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() throws Exception {
        this.registerProbeEndpoint();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(this.orderedFilters())
            .build();
        memberStore.reset();
        // 两个客户端都不允许并发登录且顶掉账号的全部会话：同账号再次登录会让旧会话失效，
        // 因此「不顶下线」只可能来自账号隔离
        this.insertClient(SYS_CLIENT, "SYS_USER", "IT_SYS", "[\"ACCOUNT\"]");
        this.insertClient(MEMBER_CLIENT, "MEMBER", "IT_APP", "[\"ACCOUNT\",\"PHONE\"]");
    }

    @AfterEach
    void tearDown() {
        sessionInvalidationService.invalidateClient(SYS_CLIENT);
        sessionInvalidationService.invalidateClient(MEMBER_CLIENT);
        jdbcTemplate.update("DELETE FROM sys_client WHERE client_id IN (?, ?)", SYS_CLIENT,
            MEMBER_CLIENT);
        // 探针映射登记在共享上下文的处理器映射上，测完注销，避免污染同 JVM 的路由清点
        handlerMapping.getHandlerMethods()
            .keySet()
            .stream()
            .filter(info -> info.getPatternValues().contains("/it/member/whoami"))
            .findFirst()
            .ifPresent(handlerMapping::unregisterMapping);
        UserContextHolder.clearContext();
    }

    /**
     * 验收 1：会员客户端能登录，令牌的登录标识是 {@code MEMBER-<id>}
     */
    @Test
    void memberClientLogsInWithCompositeLoginId() throws Exception {
        String accessToken = this.loginMember();

        assertThat(String.valueOf(StpUtil.getLoginIdByToken(accessToken))).isEqualTo("MEMBER-1");
        List<SessionView> sessions = sessionQueryService.listSessionsByUser("MEMBER", 1L);
        assertThat(sessions).hasSize(1);
        assertThat(sessions.get(0).getUsername()).isEqualTo("alice");
        assertThat(sessions.get(0).getClientId()).isEqualTo(MEMBER_CLIENT);
        // 默认账号体系下的用户 1 没有任何会话
        assertThat(sessionQueryService.listSessionsByUser(1L).stream()
            .filter(session -> MEMBER_CLIENT.equals(session.getClientId()))).isEmpty();
    }

    /**
     * 验收 2：会员 1 和系统用户 1 同时在线，互不顶下线
     */
    @Test
    void memberAndSysUserWithTheSameIdStayOnlineTogether() throws Exception {
        String memberToken = this.loginMember();
        String sysToken = this.loginAdmin();

        this.assertOnline(memberToken);
        this.assertOnline(sysToken);

        // 对照：同一账号体系内再次登录确实会顶掉旧会话，说明上面的并存来自账号隔离
        String secondMemberToken = this.loginMember();
        assertThat(this.whoami(memberToken).getStatus()).isEqualTo(401);
        this.assertOnline(secondMemberToken);
        this.assertOnline(sysToken);
    }

    /**
     * 验收 3：{@code invalidateUser("MEMBER", 1)} 只撤销会员
     */
    @Test
    void invalidatingMemberDoesNotTouchTheSysUserWithTheSameId() throws Exception {
        String memberToken = this.loginMember();
        String sysToken = this.loginAdmin();

        sessionInvalidationService.invalidateUser("MEMBER", 1L);

        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .untilAsserted(() -> assertThat(this.whoami(memberToken).getStatus()).isEqualTo(401));
        this.assertOnline(sysToken);
        assertThat(sessionQueryService.listSessionsByUser("MEMBER", 1L)).isEmpty();
        assertThat(sessionQueryService.listSessionsByUser(1L)).isNotEmpty();
    }

    /**
     * 验收 4：会员令牌刷新走会员的 provider
     */
    @Test
    void memberTokenRefreshGoesThroughTheMemberProvider() throws Exception {
        MockHttpServletResponse login = this.loginMemberResponse();
        String accessToken =
            JsonPath.read(login.getContentAsString(StandardCharsets.UTF_8), "$.data.accessToken");
        String refreshToken =
            JsonPath.read(login.getContentAsString(StandardCharsets.UTF_8), "$.data.refreshToken");
        int reloadsBeforeRefresh = memberAccountProvider.reloadCount();

        MockHttpServletResponse refreshed = this.refresh(refreshToken);

        assertThat(refreshed.getStatus()).isEqualTo(200);
        String newAccessToken = JsonPath.read(refreshed.getContentAsString(StandardCharsets.UTF_8),
            "$.data.accessToken");
        assertThat(newAccessToken).isNotEqualTo(accessToken);
        assertThat(memberAccountProvider.reloadCount()).isGreaterThan(reloadsBeforeRefresh);
        assertThat(String.valueOf(StpUtil.getLoginIdByToken(newAccessToken)))
            .isEqualTo("MEMBER-1");
        MockHttpServletResponse whoami = this.whoami(newAccessToken);
        assertThat(whoami.getStatus()).isEqualTo(200);
        assertThat((String) JsonPath.read(whoami.getContentAsString(StandardCharsets.UTF_8),
            "$.data.accountType"))
            .isEqualTo("MEMBER");
    }

    /**
     * 会员被禁用后，刷新由会员的 provider 复查并撤销会话
     */
    @Test
    void memberRefreshIsRejectedAfterTheMemberIsDisabled() throws Exception {
        MockHttpServletResponse login = this.loginMemberResponse();
        String accessToken =
            JsonPath.read(login.getContentAsString(StandardCharsets.UTF_8), "$.data.accessToken");
        String refreshToken =
            JsonPath.read(login.getContentAsString(StandardCharsets.UTF_8), "$.data.refreshToken");
        memberStore.disable(1L);

        MockHttpServletResponse refreshed = this.refresh(refreshToken);

        assertThat(refreshed.getStatus()).isEqualTo(401);
        assertThat(sessionQueryService.listSessionsByUser("MEMBER", 1L)).isEmpty();
        assertThat(this.whoami(accessToken).getStatus()).isEqualTo(401);
    }

    /**
     * 验收 5：会员令牌访问只需登录态的接口，拿到的是会员上下文，不会读到系统用户 1 的上下文
     */
    @Test
    void memberTokenReadsTheMemberContextEvenWhenTheThreadHoldsSysUserOne() throws Exception {
        String memberToken = this.loginMember();
        // 线程里残留系统用户 1 的上下文，模拟池化线程上一个请求没清理干净
        UserContext sysUser = new UserContext(Set.of("system:user:list"), Set.of(), null);
        sysUser.setId(1L);
        sysUser.setUsername("admin");
        sysUser.setAccountType("SYS_USER");
        UserContextHolder.setContext(sysUser, false);

        MockHttpServletResponse whoami = this.whoami(memberToken);

        assertThat(whoami.getStatus()).isEqualTo(200);
        String body = whoami.getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(body, "$.data.accountType")).isEqualTo("MEMBER");
        assertThat((Integer) JsonPath.read(body, "$.data.id")).isEqualTo(1);
        assertThat((String) JsonPath.read(body, "$.data.username")).isEqualTo("alice");
        assertThat((String) JsonPath.read(body, "$.data.loginId")).isEqualTo("MEMBER-1");
        assertThat((List<String>) JsonPath.read(body, "$.data.permissions"))
            .containsExactly("member:probe:view");
        // 客户端信息只来自令牌声明
        assertThat((String) JsonPath.read(body, "$.data.clientId")).isEqualTo(MEMBER_CLIENT);
        assertThat((String) JsonPath.read(body, "$.data.clientType")).isEqualTo("IT_APP");
        // 系统用户自己的令牌读到的仍是系统用户的上下文
        UserContextHolder.clearContext();
        String sysToken = this.loginAdmin();
        String sysBody = this.whoami(sysToken).getContentAsString(StandardCharsets.UTF_8);
        assertThat((String) JsonPath.read(sysBody, "$.data.accountType")).isEqualTo("SYS_USER");
        assertThat((String) JsonPath.read(sysBody, "$.data.username")).isEqualTo("admin");
        assertThat((String) JsonPath.read(sysBody, "$.data.clientType")).isEqualTo("IT_SYS");
    }

    /**
     * 验收 6：登录处理器按客户端的账号类型选择，两个账号体系的认证互不通用
     */
    @Test
    void loginHandlersAreSelectedByTheClientAccountType() throws Exception {
        // 会员客户端用 ACCOUNT 登录系统用户 admin：由会员的处理器处理，会员表里没有 admin
        MockHttpServletResponse sysCredentials = this.postLogin(
            "{\"clientId\":\"%s\",\"authType\":\"ACCOUNT\",\"username\":\"admin\",\"password\":\"%s\"}"
                .formatted(MEMBER_CLIENT, ADMIN_PASSWORD));
        assertThat((Boolean) JsonPath
            .read(sysCredentials.getContentAsString(StandardCharsets.UTF_8), "$.success"))
            .isFalse();
        assertThat((String) JsonPath.read(sysCredentials.getContentAsString(StandardCharsets.UTF_8),
            "$.msg"))
            .isEqualTo("用户名或密码不正确");

        // 会员客户端授权了 PHONE，但会员体系没有该认证方式，不会借用系统用户的 PHONE 处理器
        MockHttpServletResponse phone = this.postLogin(
            "{\"clientId\":\"%s\",\"authType\":\"PHONE\",\"phone\":\"13800000000\",\"captcha\":\"1234\"}"
                .formatted(MEMBER_CLIENT));
        assertThat(
            (String) JsonPath.read(phone.getContentAsString(StandardCharsets.UTF_8), "$.msg"))
            .isEqualTo("不支持的认证类型 [手机号]");

        // 反过来，系统用户客户端不能用会员的账号密码登录
        MockHttpServletResponse memberCredentials = this.postLogin(this.adminLoginBody(SYS_CLIENT,
            "alice", "alice-pwd"));
        assertThat((Boolean) JsonPath
            .read(memberCredentials.getContentAsString(StandardCharsets.UTF_8), "$.success"))
            .isFalse();
        assertThat((String) JsonPath
            .read(memberCredentials.getContentAsString(StandardCharsets.UTF_8), "$.msg"))
            .isEqualTo("用户名或密码不正确");

        assertThat(sessionQueryService.listSessionsByUser("MEMBER", 1L)).isEmpty();
    }

    /**
     * 验收 7：存量系统用户的登录标识仍是纯数字，Redis 键不变
     */
    @Test
    void sysUserLoginIdStaysPlainAndSessionKeyIsUnchanged() throws Exception {
        String sysToken = this.loginAdmin();

        assertThat(String.valueOf(StpUtil.getLoginIdByToken(sysToken))).isEqualTo("1");
        String plainSessionKey = StpUtil.getStpLogic().splicingKeySession("1");
        assertThat(SaManager.getSaTokenDao().getSession(plainSessionKey)).isNotNull();
        assertThat(SaManager.getSaTokenDao()
            .getSession(StpUtil.getStpLogic().splicingKeySession("SYS_USER-1"))).isNull();
        List<SessionView> sessions = sessionQueryService.listSessionsByUser(1L);
        assertThat(sessions).anyMatch(session -> SYS_CLIENT.equals(session.getClientId())
            && session.getAccountType() == null);
        // 会员的账号级 Session 在另一个键下
        this.loginMember();
        assertThat(SaManager.getSaTokenDao()
            .getSession(StpUtil.getStpLogic().splicingKeySession("MEMBER-1"))).isNotNull();
    }

    // 探针没有控制器注解，直接登记到应用的处理器映射上，请求照常经过 Sa-Token 拦截器
    private void registerProbeEndpoint() throws NoSuchMethodException {
        RequestMappingInfo info = RequestMappingInfo.paths("/it/member/whoami")
            .methods(RequestMethod.GET)
            .build();
        if (!handlerMapping.getHandlerMethods().containsKey(info)) {
            handlerMapping.registerMapping(info, memberProbeController, MemberProbeController.class
                .getDeclaredMethod("whoami"));
        }
    }

    // 与 @AutoConfigureMockMvc 一致：容器里的 Filter 与 FilterRegistrationBean 都按顺序挂上。
    // Sa-Token 的上下文过滤器是后一种，必须先于依赖它的 CORS 过滤器与拦截器执行。
    private Filter[] orderedFilters() {
        Map<Filter, Integer> orders = new IdentityHashMap<>();
        webApplicationContext.getBeansOfType(Filter.class)
            .values()
            .forEach(filter -> orders.put(filter, filter instanceof Ordered ordered
                ? ordered.getOrder()
                : OrderUtils.getOrder(filter.getClass(), Ordered.LOWEST_PRECEDENCE)));
        webApplicationContext.getBeansOfType(FilterRegistrationBean.class)
            .values()
            .forEach(registration -> orders.put((Filter) registration.getFilter(), registration
                .getOrder()));
        return orders.entrySet()
            .stream()
            .sorted(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .toArray(Filter[]::new);
    }

    private void insertClient(String clientId, String accountType, String clientType,
        String authTypes) {
        jdbcTemplate.update("DELETE FROM sys_client WHERE client_id = ?", clientId);
        jdbcTemplate.update("INSERT INTO sys_client (client_id, name, client_type, account_type, "
            + "auth_type, active_timeout, timeout, refresh_token_timeout, "
            + "refresh_token_idle_timeout, refresh_token_mode, is_concurrent, replaced_range, "
            + "max_login_count, status, create_user, create_time) VALUES (?, ?, ?, ?, ?, -1, "
            + "86400, 2592000, 0, 'BODY', b'0', 'ALL_DEVICE_TYPE', -1, 1, 1, NOW())", clientId,
            clientId, clientType, accountType, authTypes);
    }

    private String loginMember() throws Exception {
        return JsonPath.read(this.loginMemberResponse().getContentAsString(StandardCharsets.UTF_8),
            "$.data.accessToken");
    }

    private MockHttpServletResponse loginMemberResponse() throws Exception {
        MockHttpServletResponse response = this.postLogin(
            "{\"clientId\":\"%s\",\"authType\":\"ACCOUNT\",\"username\":\"alice\",\"password\":\"alice-pwd\"}"
                .formatted(MEMBER_CLIENT));
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(response.getContentAsString(StandardCharsets.UTF_8),
            "$.success")).isTrue();
        return response;
    }

    private String loginAdmin() throws Exception {
        MockHttpServletResponse response = this.postLogin(this.adminLoginBody(SYS_CLIENT, "admin",
            ADMIN_PASSWORD));
        assertThat((Boolean) JsonPath.read(response.getContentAsString(StandardCharsets.UTF_8),
            "$.success"))
            .as(response.getContentAsString(StandardCharsets.UTF_8))
            .isTrue();
        return JsonPath.read(response.getContentAsString(StandardCharsets.UTF_8),
            "$.data.accessToken");
    }

    // 账号登录请求体：密码经 RSA 公钥加密，验证码预置在缓存里（种子数据默认开启验证码）。
    private String adminLoginBody(String clientId, String username, String password) {
        String uuid = "it-multi-account-" + CAPTCHA_SEQ.incrementAndGet();
        RedisUtils.set(CacheConstants.CAPTCHA_KEY_PREFIX + uuid, "ABCD", Duration.ofMinutes(1));
        String encrypted = Base64.encode(SecureUtil.rsa(null, RsaProperties.publicKey())
            .encrypt(password, KeyType.PublicKey));
        return ("{\"clientId\":\"%s\",\"authType\":\"ACCOUNT\",\"username\":\"%s\","
            + "\"password\":\"%s\",\"captcha\":\"ABCD\",\"uuid\":\"%s\"}").formatted(clientId,
                username, encrypted, uuid);
    }

    private MockHttpServletResponse postLogin(String body) throws Exception {
        return this.send(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(body));
    }

    private MockHttpServletResponse refresh(String refreshToken) throws Exception {
        return this.send(post("/auth/refresh").contentType(MediaType.APPLICATION_JSON)
            .content("{\"refreshToken\":\"%s\"}".formatted(refreshToken)));
    }

    private void assertOnline(String accessToken) throws Exception {
        MockHttpServletResponse response = this.whoami(accessToken);
        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(response.getStatus()).as(body).isEqualTo(200);
        assertThat((Boolean) JsonPath.read(body, "$.success")).as(body).isTrue();
    }

    private MockHttpServletResponse whoami(String accessToken) throws Exception {
        return this.send(get("/it/member/whoami").header("Authorization", "Bearer " + accessToken));
    }

    private MockHttpServletResponse send(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request.header("X-Tenant-Id", TENANT_ID))
            .andReturn()
            .getResponse();
    }
}

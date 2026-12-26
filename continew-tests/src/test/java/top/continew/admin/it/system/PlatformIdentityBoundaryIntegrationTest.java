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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.filter.SaTokenContextFilterForJakartaServlet;
import cn.dev33.satoken.secure.SaSecureUtil;
import cn.dev33.satoken.sign.template.SaSignTemplate;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.json.JSONUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.service.AuthTokenService;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.open.model.req.AppReq;
import top.continew.admin.open.model.resp.AppSecretResp;
import top.continew.admin.open.service.AppService;
import top.continew.admin.system.enums.OptionCategoryEnum;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.service.ClientService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 平台共享配置入口的真实 Spring MVC 与 AOP 链路集成测试（L2）
 *
 * <p>
 * 通过真实 MockMvc 请求、真实登录签发令牌与 SQL 授予的菜单权限覆盖拦截器、CRUD
 * 切面与控制器守卫的组合顺序：自定义 {@code @SaCheckPermission} 接口（参数管理）由
 * {@code SaInterceptor.preHandle} 先校验功能权限，再由控制器调用平台账号守卫；继承
 * CRUD 接口（字典管理）由 CRUD AOP 先调用控制器 {@code preHandle} 中的平台账号守卫，
 * 再执行 {@code super.preHandle} 的权限码校验。未登录、无权限、普通租户持有相同权限码、
 * 伪造租户请求头与 AK/SK 签名请求均须被拒绝且不改变数据库、参数缓存与会话有效性；
 * 平台账号持有权限码时作为成功对照。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class PlatformIdentityBoundaryIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final String CLIENT_ID = "ef51c9a3e9046c4f2ea45142c8a8344a";
    private static final Long SITE_TITLE_OPTION_ID = 1L;
    private static final String SITE_TITLE_CODE = "SITE_TITLE";
    private static final String TENANT_HEADER = "X-Tenant-Id";
    private static final String TENANT_CODE_HEADER = "X-Tenant-Code";
    private static final String PLATFORM_ACCOUNT_DENIED = "仅平台账号可执行该操作";
    private static final String TENANT_FORBIDDEN = "您当前没有访问该租户的权限";
    private static final String PERMISSION_DENIED = "没有访问权限，请联系管理员授权";
    private static final String PLATFORM_ACCOUNT_REQUIRED_CODE = "system.platform.accountRequired";
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);
    private static final String DICT_CODE = "qa_pf_dict_" + SUFFIX;

    private static final Long PROBE_PACKAGE_ID = 994101L;
    private static final Long PROBE_TENANT_ID = 994001L;
    private static final Long PROBE_TENANT_DEPT_ID = 994301L;
    private static final Long PROBE_PLATFORM_DEPT_ID = 994302L;
    private static final Long PROBE_TENANT_ROLE_ID = 994401L;
    private static final Long PROBE_PLATFORM_ROLE_ID = 994402L;
    private static final Long PROBE_NOPERM_ROLE_ID = 994403L;
    private static final Long PROBE_TENANT_USER_ID = 994201L;
    private static final Long PROBE_PLATFORM_USER_ID = 994202L;
    private static final Long PROBE_NOPERM_USER_ID = 994203L;

    private static final Long SITE_CONFIG_UPDATE_MENU_ID = 1162L;
    private static final Long DICT_CREATE_MENU_ID = 1133L;

    @Autowired
    private WebApplicationContext webApplicationContext;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private AuthTokenService authTokenService;
    @Autowired
    private ClientService clientService;
    @Autowired
    private UserService userService;
    @Autowired
    private OptionService optionService;
    @Autowired
    private AppService appService;
    @Autowired
    private RefreshTokenService refreshTokenService;

    private MockMvc mockMvc;
    private final List<String> issuedTokens = new ArrayList<>();
    private String baselineOptionValue;
    private Long probeAppId;
    private String appAccessKey;
    private String appSecretKey;

    @BeforeEach
    void setUpFixtures() {
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(new SaTokenContextFilterForJakartaServlet())
            .build();
        cleanupFixtures();
        insertProbeFixtures();
        baselineOptionValue = "qa-baseline-" + SUFFIX;
        jdbcTemplate.update("UPDATE sys_option SET value = ? WHERE id = ?", baselineOptionValue,
            SITE_TITLE_OPTION_ID);
        clearOptionCaches();
    }

    @AfterEach
    void cleanUp() {
        clearIssuedSessions();
        cleanupFixtures();
        jdbcTemplate.update("UPDATE sys_option SET value = NULL WHERE id = ?",
            SITE_TITLE_OPTION_ID);
        clearOptionCaches();
        TenantContextHolder.clear();
        UserContextHolder.clearContext();
    }

    /**
     * 匿名请求在两个入口均被认证拦截，数据库与参数缓存无副作用
     */
    @Test
    void anonymousRequestsShouldBeRejectedWithoutSideEffects() throws Exception {
        Map<String, String> cachedBefore = warmSiteOptionCache();
        String attemptedValue = "anonymous-attempt-" + SUFFIX;

        MvcResult optionResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)),
            optionBody(attemptedValue))).andReturn();
        MvcResult dictResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.post("/system/dict").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)),
            dictBody())).andReturn();

        assertBusinessResponse(optionResult, 401, "401", "您的登录状态已过期，请重新登录");
        assertBusinessResponse(dictResult, 401, "401", "您的登录状态已过期，请重新登录");
        assertNoOptionOrDictSideEffects(attemptedValue, cachedBefore);
    }

    /**
     * 平台账号无权限码时两个入口均被功能权限拒绝，数据库与参数缓存无副作用
     */
    @Test
    void platformAccountWithoutPermissionShouldBeRejectedWithoutSideEffects() throws Exception {
        String token = issueToken(PROBE_NOPERM_USER_ID, DEFAULT_TENANT_ID);
        Map<String, String> cachedBefore = warmSiteOptionCache();
        String attemptedValue = "noperm-attempt-" + SUFFIX;

        MvcResult optionResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)).header("Authorization", "Bearer " + token),
            optionBody(attemptedValue))).andReturn();
        MvcResult dictResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.post("/system/dict").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)).header("Authorization", "Bearer " + token),
            dictBody())).andReturn();

        assertBusinessResponse(optionResult, 403, "403", PERMISSION_DENIED);
        assertBusinessResponse(dictResult, 403, "403", PERMISSION_DENIED);
        assertNoOptionOrDictSideEffects(attemptedValue, cachedBefore);
        assertTokenUsable(token, DEFAULT_TENANT_ID);
    }

    /**
     * 普通租户即使经 SQL 授予相同权限码，两个入口的拒绝仍分别来自各自守卫顺序，
     * 且数据库、参数缓存与会话均无副作用
     */
    @Test
    void ordinaryTenantWithSamePermissionShouldBeRejectedByPlatformGuard() throws Exception {
        String token = issueToken(PROBE_TENANT_USER_ID, PROBE_TENANT_ID);
        Map<String, String> cachedBefore = warmSiteOptionCache();
        String attemptedValue = "tenant-attempt-" + SUFFIX;

        MvcResult optionResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(PROBE_TENANT_ID)).header("Authorization", "Bearer " + token),
            optionBody(attemptedValue))).andReturn();
        MvcResult dictResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.post("/system/dict").header(TENANT_HEADER,
                String.valueOf(PROBE_TENANT_ID)).header("Authorization", "Bearer " + token),
            dictBody())).andReturn();

        assertBusinessResponse(optionResult, 200, PLATFORM_ACCOUNT_REQUIRED_CODE,
            PLATFORM_ACCOUNT_DENIED);
        assertBusinessResponse(dictResult, 200, PLATFORM_ACCOUNT_REQUIRED_CODE,
            PLATFORM_ACCOUNT_DENIED);
        assertNoOptionOrDictSideEffects(attemptedValue, cachedBefore);
        assertTokenUsable(token, PROBE_TENANT_ID);
    }

    /**
     * 伪造租户请求头与令牌租户声明不一致时被会话租户边界拦截，不写入数据库与缓存
     */
    @Test
    void forgedTenantRequestHeadersShouldBeRejectedWithoutSideEffects() throws Exception {
        String platformToken = issueToken(PROBE_PLATFORM_USER_ID, DEFAULT_TENANT_ID);
        String tenantToken = issueToken(PROBE_TENANT_USER_ID, PROBE_TENANT_ID);
        Map<String, String> cachedBefore = warmSiteOptionCache();
        String attemptedValue = "forged-attempt-" + SUFFIX;
        String tenantCode = probeTenantCode();

        MvcResult forgedId = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(PROBE_TENANT_ID)).header("Authorization", "Bearer " + platformToken),
            optionBody(attemptedValue))).andReturn();
        MvcResult forgedCode = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_CODE_HEADER, tenantCode)
                .header("Authorization", "Bearer " + platformToken),
            optionBody(attemptedValue))).andReturn();
        MvcResult ordinaryToDefault = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)).header("Authorization", "Bearer " + tenantToken),
            optionBody(attemptedValue))).andReturn();

        assertBusinessResponse(forgedId, 403, "403", TENANT_FORBIDDEN);
        assertBusinessResponse(forgedCode, 403, "403", TENANT_FORBIDDEN);
        assertBusinessResponse(ordinaryToDefault, 403, "403", TENANT_FORBIDDEN);
        assertNoOptionOrDictSideEffects(attemptedValue, cachedBefore);
        assertTokenUsable(platformToken, DEFAULT_TENANT_ID);
        assertTokenUsable(tenantToken, PROBE_TENANT_ID);
    }

    /**
     * AK/SK 签名请求没有平台账号身份，即使携带伪造租户请求头也被守卫拒绝，不产生副作用
     */
    @Test
    void signedRequestWithoutPlatformAccountShouldBeRejectedWithoutSideEffects() throws Exception {
        Map<String, String> cachedBefore = warmSiteOptionCache();
        String attemptedValue = "signed-attempt-" + SUFFIX;
        MockHttpServletRequestBuilder optionBuilder = jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(PROBE_TENANT_ID)),
            optionBody(attemptedValue));
        signedParams().forEach(optionBuilder::param);
        MvcResult optionResult = mockMvc.perform(optionBuilder).andReturn();

        MockHttpServletRequestBuilder dictBuilder = jsonRequest(
            MockMvcRequestBuilders.post("/system/dict").header(TENANT_HEADER,
                String.valueOf(PROBE_TENANT_ID)),
            dictBody());
        signedParams().forEach(dictBuilder::param);
        MvcResult dictResult = mockMvc.perform(dictBuilder).andReturn();

        assertBusinessResponse(optionResult, 200, PLATFORM_ACCOUNT_REQUIRED_CODE,
            PLATFORM_ACCOUNT_DENIED);
        assertBusinessResponse(dictResult, 200, PLATFORM_ACCOUNT_REQUIRED_CODE,
            PLATFORM_ACCOUNT_DENIED);
        assertNoOptionOrDictSideEffects(attemptedValue, cachedBefore);
    }

    /**
     * 平台账号持有权限码时两个入口均成功，作为真实链路成功对照
     */
    @Test
    void platformAccountWithPermissionShouldSucceedAsControl() throws Exception {
        String token = issueToken(PROBE_PLATFORM_USER_ID, DEFAULT_TENANT_ID);
        String updatedValue = "platform-updated-" + SUFFIX;

        MvcResult optionResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.put("/system/option").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)).header("Authorization", "Bearer " + token),
            optionBody(updatedValue))).andReturn();
        MvcResult dictResult = mockMvc.perform(jsonRequest(
            MockMvcRequestBuilders.post("/system/dict").header(TENANT_HEADER,
                String.valueOf(DEFAULT_TENANT_ID)).header("Authorization", "Bearer " + token),
            dictBody())).andReturn();

        assertBusinessResponse(optionResult, 200, "0", "操作成功");
        assertBusinessResponse(dictResult, 200, "0", "操作成功");
        assertThat(jdbcTemplate.queryForObject("SELECT value FROM sys_option WHERE id = ?",
            String.class, SITE_TITLE_OPTION_ID)).isEqualTo(updatedValue);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_dict WHERE code = ?",
            Long.class, DICT_CODE)).isEqualTo(1L);
        assertTokenUsable(token, DEFAULT_TENANT_ID);
    }

    private void insertProbeFixtures() {
        jdbcTemplate.update("INSERT INTO tenant_package (id, name, create_user, create_time) "
            + "VALUES (?, ?, 1, NOW())", PROBE_PACKAGE_ID, "qa_pf_pkg_" + SUFFIX);
        jdbcTemplate.update("INSERT INTO tenant_package_menu (package_id, menu_id) VALUES (?, ?)",
            PROBE_PACKAGE_ID, SITE_CONFIG_UPDATE_MENU_ID);
        jdbcTemplate.update("INSERT INTO tenant_package_menu (package_id, menu_id) VALUES (?, ?)",
            PROBE_PACKAGE_ID, DICT_CREATE_MENU_ID);
        jdbcTemplate.update("INSERT INTO tenant (id, name, code, package_id, create_user, "
            + "create_time) VALUES (?, ?, ?, ?, 1, NOW())", PROBE_TENANT_ID,
            "qa_pf_tenant_" + SUFFIX, probeTenantCode(), PROBE_PACKAGE_ID);
        jdbcTemplate.update("INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, "
            + "is_system, create_user, create_time, deleted, tenant_id) "
            + "VALUES (?, ?, 0, '', 1, 1, b'0', 1, NOW(), 0, ?)", PROBE_TENANT_DEPT_ID,
            "qa_pf_dept_" + SUFFIX, PROBE_TENANT_ID);
        jdbcTemplate.update("INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, "
            + "is_system, create_user, create_time, deleted, tenant_id) "
            + "VALUES (?, ?, 0, '', 1, 1, b'0', 1, NOW(), 0, ?)", PROBE_PLATFORM_DEPT_ID,
            "qa_pf_pdept_" + SUFFIX, DEFAULT_TENANT_ID);
        insertRole(PROBE_TENANT_ROLE_ID, "qa_pf_trole_" + SUFFIX, PROBE_TENANT_ID);
        insertRole(PROBE_PLATFORM_ROLE_ID, "qa_pf_prole_" + SUFFIX, DEFAULT_TENANT_ID);
        insertRole(PROBE_NOPERM_ROLE_ID, "qa_pf_nrole_" + SUFFIX, DEFAULT_TENANT_ID);
        insertRoleMenu(PROBE_TENANT_ROLE_ID, PROBE_TENANT_ID, SITE_CONFIG_UPDATE_MENU_ID);
        insertRoleMenu(PROBE_TENANT_ROLE_ID, PROBE_TENANT_ID, DICT_CREATE_MENU_ID);
        insertRoleMenu(PROBE_PLATFORM_ROLE_ID, DEFAULT_TENANT_ID, SITE_CONFIG_UPDATE_MENU_ID);
        insertRoleMenu(PROBE_PLATFORM_ROLE_ID, DEFAULT_TENANT_ID, DICT_CREATE_MENU_ID);
        insertUser(PROBE_TENANT_USER_ID, "qa_pf_tuser_" + SUFFIX, PROBE_TENANT_DEPT_ID,
            PROBE_TENANT_ID);
        insertUser(PROBE_PLATFORM_USER_ID, "qa_pf_puser_" + SUFFIX, PROBE_PLATFORM_DEPT_ID,
            DEFAULT_TENANT_ID);
        insertUser(PROBE_NOPERM_USER_ID, "qa_pf_nuser_" + SUFFIX, PROBE_PLATFORM_DEPT_ID,
            DEFAULT_TENANT_ID);
        insertUserRole(PROBE_TENANT_USER_ID, PROBE_TENANT_ROLE_ID, PROBE_TENANT_ID);
        insertUserRole(PROBE_PLATFORM_USER_ID, PROBE_PLATFORM_ROLE_ID, DEFAULT_TENANT_ID);
        insertUserRole(PROBE_NOPERM_USER_ID, PROBE_NOPERM_ROLE_ID, DEFAULT_TENANT_ID);
        PlatformTranslationFixture.run(DEFAULT_TENANT_ID, "system:app:create", () -> {
            AppReq appReq = new AppReq();
            appReq.setName("qa_pf_app_" + SUFFIX);
            appReq.setStatus(DisEnableStatusEnum.ENABLE);
            probeAppId = appService.create(appReq);
            AppSecretResp secret = appService.getSecret(probeAppId);
            appAccessKey = secret.getAccessKey();
            appSecretKey = secret.getSecretKey();
        });
    }

    private void insertRole(Long roleId, String code, Long tenantId) {
        jdbcTemplate.update("INSERT INTO sys_role (id, name, code, data_scope, sort, is_system, "
            + "menu_check_strictly, dept_check_strictly, create_user, create_time, deleted, "
            + "tenant_id) VALUES (?, ?, ?, 4, 999, b'0', b'1', b'1', 1, NOW(), 0, ?)", roleId,
            code, code, tenantId);
    }

    private void insertRoleMenu(Long roleId, Long tenantId, Long menuId) {
        jdbcTemplate.update("INSERT INTO sys_role_menu (role_id, menu_id, tenant_id) "
            + "VALUES (?, ?, ?)", roleId, menuId, tenantId);
    }

    private void insertUser(Long userId, String username, Long deptId, Long tenantId) {
        jdbcTemplate.update("INSERT INTO sys_user (id, username, nickname, gender, status, "
            + "is_system, dept_id, create_user, create_time, deleted, tenant_id) "
            + "VALUES (?, ?, ?, 0, 1, b'0', ?, 1, NOW(), 0, ?)", userId, username, username,
            deptId, tenantId);
    }

    private void insertUserRole(Long userId, Long roleId, Long tenantId) {
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id, tenant_id) "
            + "VALUES (?, ?, ?)", userId, roleId, tenantId);
    }

    private void cleanupFixtures() {
        deleteByRoleIds();
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id IN (?, ?, ?)",
            PROBE_TENANT_USER_ID, PROBE_PLATFORM_USER_ID, PROBE_NOPERM_USER_ID);
        jdbcTemplate.update("DELETE FROM sys_dict WHERE code = ?", DICT_CODE);
        if (probeAppId != null) {
            jdbcTemplate.update("DELETE FROM sys_app WHERE id = ?", probeAppId);
            probeAppId = null;
        }
        appAccessKey = null;
        appSecretKey = null;
        jdbcTemplate.update("DELETE FROM sys_user WHERE id IN (?, ?, ?)", PROBE_TENANT_USER_ID,
            PROBE_PLATFORM_USER_ID, PROBE_NOPERM_USER_ID);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id IN (?, ?, ?)", PROBE_TENANT_ROLE_ID,
            PROBE_PLATFORM_ROLE_ID, PROBE_NOPERM_ROLE_ID);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?)", PROBE_TENANT_DEPT_ID,
            PROBE_PLATFORM_DEPT_ID);
        jdbcTemplate.update("DELETE FROM tenant WHERE id = ?", PROBE_TENANT_ID);
        jdbcTemplate.update("DELETE FROM tenant_package_menu WHERE package_id = ?",
            PROBE_PACKAGE_ID);
        jdbcTemplate.update("DELETE FROM tenant_package WHERE id = ?", PROBE_PACKAGE_ID);
    }

    private void deleteByRoleIds() {
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE role_id IN (?, ?, ?)",
            PROBE_TENANT_ROLE_ID, PROBE_PLATFORM_ROLE_ID, PROBE_NOPERM_ROLE_ID);
    }

    private String issueToken(Long userId, Long tenantId) {
        SaTokenContext previousSaContext = SaManager.getSaTokenContext();
        RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
        UserContextHolder.clearContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        try {
            AtomicReference<UserDO> userRef = new AtomicReference<>();
            AtomicReference<ClientResp> clientRef = new AtomicReference<>();
            TenantUtils.execute(tenantId, () -> userRef.set(userService.getById(userId)));
            TenantUtils.execute(DEFAULT_TENANT_ID, () -> clientRef.set(clientService
                .getByClientId(CLIENT_ID)));
            MockHttpServletRequest request = new MockHttpServletRequest();
            request.setRemoteAddr("127.0.0.1");
            LoginResp loginResp = authTokenService.issue(userRef.get(), clientRef.get(), tenantId,
                request, new MockHttpServletResponse());
            issuedTokens.add(loginResp.getAccessToken());
            return loginResp.getAccessToken();
        } finally {
            UserContextHolder.clearContext();
            RequestContextHolder.setRequestAttributes(previousRequest);
            SaTokenContextMockUtil.clearContext();
            SaManager.setSaTokenContext(previousSaContext);
        }
    }

    private void clearIssuedSessions() {
        SaTokenContext previousSaContext = SaManager.getSaTokenContext();
        RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        try {
            for (String token : issuedTokens) {
                StpUtil.logoutByTokenValue(token);
            }
            refreshTokenService.revokeByUser(PROBE_TENANT_USER_ID);
            refreshTokenService.revokeByUser(PROBE_PLATFORM_USER_ID);
            refreshTokenService.revokeByUser(PROBE_NOPERM_USER_ID);
        } finally {
            issuedTokens.clear();
            UserContextHolder.clearContext();
            RequestContextHolder.setRequestAttributes(previousRequest);
            SaTokenContextMockUtil.clearContext();
            SaManager.setSaTokenContext(previousSaContext);
        }
    }

    private void assertTokenUsable(String token, Long tenantId) throws Exception {
        MvcResult result = mockMvc.perform(MockMvcRequestBuilders.get("/auth/user/info")
            .header(TENANT_HEADER, String.valueOf(tenantId))
            .header("Authorization", "Bearer " + token)
            .header("Accept-Language", "zh-CN")).andReturn();
        assertThat(result.getResponse().getStatus()).as("拒绝请求不得使令牌失效").isEqualTo(200);
        assertThat(responseCode(result)).as("令牌仍应可读取用户信息").isEqualTo("0");
    }

    private Map<String, String> warmSiteOptionCache() {
        AtomicReference<Map<String, String>> ref = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> ref.set(optionService
            .getByCategory(OptionCategoryEnum.SITE)));
        assertThat(ref.get()).containsEntry(SITE_TITLE_CODE, baselineOptionValue);
        return ref.get();
    }

    private void assertNoOptionOrDictSideEffects(String attemptedValue,
        Map<String, String> cachedBefore) {
        assertThat(jdbcTemplate.queryForObject("SELECT value FROM sys_option WHERE id = ?",
            String.class, SITE_TITLE_OPTION_ID)).as("拒绝请求不得修改参数值")
            .isEqualTo(baselineOptionValue);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_dict WHERE code = ?",
            Long.class, DICT_CODE)).as("拒绝请求不得创建字典").isZero();
        Object cachedAfter = CacheUtils.get(CacheConstants.OPTION_KEY_PREFIX + "MAP:",
            OptionCategoryEnum.SITE.name());
        assertThat(cachedAfter).as("拒绝请求不得改变参数分类缓存").isEqualTo(cachedBefore);
        assertThat(RedisUtils.<String>get(CacheConstants.OPTION_KEY_PREFIX + SITE_TITLE_CODE))
            .as("拒绝请求不得写入参数 Redis 缓存").isNull();
        assertThat(attemptedValue).isNotEqualTo(baselineOptionValue);
    }

    private void clearOptionCaches() {
        CacheUtils.evictAll(CacheConstants.OPTION_KEY_PREFIX + "MAP:");
        RedisUtils.deleteByPattern(CacheConstants.OPTION_KEY_PREFIX + "*");
    }

    private Map<String, String> signedParams() {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("accessKey", appAccessKey);
        params.put(SaSignTemplate.timestamp, String.valueOf(System.currentTimeMillis()));
        params.put(SaSignTemplate.nonce, UUID.randomUUID().toString().replace("-", ""));
        TreeMap<String, String> signSource = new TreeMap<>(params);
        signSource.put(SaSignTemplate.key, appSecretKey);
        String joined = new SaSignTemplate().joinParamsDictSort(signSource);
        params.put(SaSignTemplate.sign, SaSecureUtil.md5(joined));
        return params;
    }

    private MockHttpServletRequestBuilder jsonRequest(MockHttpServletRequestBuilder builder,
        String body) {
        return builder.contentType(MediaType.APPLICATION_JSON)
            .content(body)
            .header("Accept-Language", "zh-CN");
    }

    private String optionBody(String value) {
        return "[{\"id\":%d,\"code\":\"%s\",\"value\":\"%s\"}]".formatted(SITE_TITLE_OPTION_ID,
            SITE_TITLE_CODE, value);
    }

    private String dictBody() {
        return "{\"name\":\"%s\",\"code\":\"%s\",\"description\":\"platform boundary probe\"}"
            .formatted(DICT_CODE, DICT_CODE);
    }

    private String probeTenantCode() {
        return "qa_pf_tc_" + SUFFIX;
    }

    private void assertBusinessResponse(MvcResult result, int expectedStatus, String expectedCode,
        String expectedMessage) throws Exception {
        assertThat(result.getResponse().getStatus()).isEqualTo(expectedStatus);
        String body = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).as("响应体不应为空").isNotBlank();
        assertThat(JSONUtil.parseObj(body).getStr("code")).isEqualTo(expectedCode);
        assertThat(JSONUtil.parseObj(body).getStr("msg")).contains(expectedMessage);
    }

    private String responseCode(MvcResult result) throws Exception {
        return JSONUtil.parseObj(result.getResponse().getContentAsString(StandardCharsets.UTF_8))
            .getStr("code");
    }
}

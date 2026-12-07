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

import cn.dev33.satoken.stp.StpUtil;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.bind.annotation.ResponseBody;
import top.continew.admin.auth.LoginHandler;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.AccountLoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.service.AuthTokenService;
import top.continew.admin.common.api.auth.AccountProvider;
import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.context.UserExtraContext;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.web.model.R;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 假的 {@code MEMBER} 账号体系，演示业务项目接入独立用户表需要提供的全部组件：
 * 账号体系 provider、登录处理器，数据放内存。探针接口用来观察令牌访问时拿到的上下文。
 *
 * <p>用普通 {@code @Configuration} 而不是 {@code @TestConfiguration}，随包扫描进集成测试共用的
 * 那一个 Spring 上下文：同一 JVM 里的第二个上下文会和第一个争用 CosId 机器号，拖垮其后的用例。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Configuration(proxyBeanMethods = false)
class MemberAccountFixture {

    static final String MEMBER = "MEMBER";

    @Bean
    MemberStore memberStore() {
        return new MemberStore();
    }

    @Bean
    MemberAccountProvider memberAccountProvider(MemberStore store) {
        return new MemberAccountProvider(store);
    }

    @Bean
    MemberAccountLoginHandler memberAccountLoginHandler(MemberStore store,
        AuthTokenService authTokenService) {
        return new MemberAccountLoginHandler(store, authTokenService);
    }

    @Bean
    MemberProbeController memberProbeController() {
        return new MemberProbeController();
    }

    /**
     * 会员数据：内存中的会员表，主键与系统用户 1 相同。
     */
    static class MemberStore {

        private final Map<Long, Member> members = new ConcurrentHashMap<>();

        void reset() {
            members.clear();
            members.put(1L, new Member(1L, "alice", "alice-pwd", false));
        }

        Member get(Long id) {
            return members.get(id);
        }

        Member findByUsername(String username) {
            return members.values()
                .stream()
                .filter(member -> member.username().equals(username))
                .findFirst()
                .orElse(null);
        }

        void disable(Long id) {
            Member member = members.get(id);
            members.put(id, new Member(id, member.username(), member.password(), true));
        }
    }

    record Member(Long id, String username, String password, boolean disabled) {
    }

    record MemberAccount(Member member) implements AuthAccount {

        @Override
        public Long getId() {
            return member.id();
        }

        @Override
        public String getUsername() {
            return member.username();
        }

        @Override
        public String getNickname() {
            return "会员 " + member.username();
        }
    }

    static class MemberAccountProvider implements AccountProvider {

        private final MemberStore store;
        private final AtomicInteger reloadCount = new AtomicInteger();

        MemberAccountProvider(MemberStore store) {
            this.store = store;
        }

        int reloadCount() {
            return reloadCount.get();
        }

        @Override
        public String getAccountType() {
            return MEMBER;
        }

        @Override
        public String getLabel() {
            return "会员";
        }

        @Override
        public AuthAccount reload(Long accountId, Long tenantId) {
            reloadCount.incrementAndGet();
            Member member = store.get(accountId);
            if (member == null) {
                return null;
            }
            AdminMessages.check(member.disabled(), "auth.account.disabled");
            return new MemberAccount(member);
        }

        @Override
        public UserContext buildContext(AuthAccount account, Long tenantId) {
            // 上下文要写进 Sa-Token 的 Session，集合须是类型白名单里的 JDK 集合，不能用 Set.of
            return new UserContext(new HashSet<>(Set.of("member:probe:view")), new HashSet<>(),
                null);
        }
    }

    static class MemberAccountLoginHandler implements LoginHandler<AccountLoginReq> {

        private final MemberStore store;
        private final AuthTokenService authTokenService;

        MemberAccountLoginHandler(MemberStore store, AuthTokenService authTokenService) {
            this.store = store;
            this.authTokenService = authTokenService;
        }

        @Override
        public LoginResp login(AccountLoginReq req, ClientResp client, HttpServletRequest request,
            HttpServletResponse response) {
            Member member = store.findByUsername(req.getUsername());
            AdminMessages.reject(member == null || !member.password().equals(req.getPassword()),
                "auth.login.credentialsInvalid");
            return authTokenService.issue(MEMBER, new MemberAccount(member), client,
                TenantContextHolder.getTenantId(), request, response);
        }

        @Override
        public void preLogin(AccountLoginReq req, ClientResp client, HttpServletRequest request) {
        }

        @Override
        public void postLogin(AccountLoginReq req, ClientResp client, HttpServletRequest request) {
        }

        @Override
        public AuthTypeEnum getAuthType() {
            return AuthTypeEnum.ACCOUNT;
        }

        @Override
        public String getAccountType() {
            return MEMBER;
        }
    }

    /**
     * 只需登录态的探针接口，返回当前请求在持有者里读到的上下文与令牌声明。
     *
     * <p>不加控制器注解，由测试把它登记到应用的处理器映射上，因此不经过全局响应包装，
     * 直接返回 {@link R}。</p>
     */
    static class MemberProbeController {

        @ResponseBody
        R whoami() {
            UserContext context = UserContextHolder.getContext();
            UserExtraContext extra = UserContextHolder.getExtraContext();
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("accountType", context.getAccountType());
            result.put("id", context.getId());
            result.put("username", context.getUsername());
            result.put("permissions", context.getPermissions());
            result.put("loginId", String.valueOf(StpUtil.getLoginId()));
            result.put("clientId", extra.getClientId());
            result.put("clientType", extra.getClientType());
            return R.ok(result);
        }
    }
}

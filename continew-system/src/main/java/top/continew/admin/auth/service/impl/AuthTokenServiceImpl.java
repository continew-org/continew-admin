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

package top.continew.admin.auth.service.impl;

import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.util.ObjectUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.continew.admin.auth.adapter.RefreshClientPolicyMapper;
import top.continew.admin.auth.adapter.RefreshSessionPrincipalAdapter;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.service.AuthTokenService;
import top.continew.admin.auth.support.AccountProviderRegistry;
import top.continew.admin.common.api.auth.AccountProvider;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.context.SessionContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.service.ClientService;
import top.continew.starter.auth.refresh.token.api.AuthAccountId;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.auth.refresh.token.enums.RefreshTokenModeEnum;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.model.AuthSecurityVersion;
import top.continew.starter.auth.refresh.token.model.RefreshClientPolicy;
import top.continew.starter.auth.refresh.token.model.RefreshSession;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService.LoginAttempt;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * 统一 Access Token 签发实现。
 *
 * <p>Access Token 使用 Sa-Token 管理，Refresh Token 则由独立的 Redis 会话服务管理。
 * 两者职责分离：Access Token 负责短期接口访问，Refresh Token 负责在 Access Token
 * 过期后安全地轮换新令牌。账号状态与权限上下文由账号类型对应的
 * {@link AccountProvider} 提供，本类不感知具体的用户表。</p>
 *
 * @author luoqiz
 * @author KAI
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthTokenServiceImpl implements AuthTokenService {

    private static final String CLIENT_ID = "clientId";

    private final ClientService clientService;
    private final RefreshTokenService refreshTokenService;
    private final TenantApi tenantApi;
    private final AccountProviderRegistry accountProviderRegistry;

    @Override
    public LoginResp issue(String accountType, AuthAccount account, ClientResp client,
        Long tenantId, HttpServletRequest request, HttpServletResponse response) {
        return this.issueNewSession(AccountTypes.normalize(accountType), account, client,
            tenantId, request, response);
    }

    @Override
    public LoginResp issueAccessToken(String accountType, AuthAccount account, ClientResp client,
        Long tenantId, RefreshSession refreshSession, HttpServletRequest request,
        HttpServletResponse response) {
        // 刷新场景只重新签发短期 Access Token，Refresh Session 的轮换由专门服务完成。
        Objects.requireNonNull(refreshSession, "刷新场景必须提供 Refresh Session");
        AccountProvider provider = accountProviderRegistry.require(accountType);
        // 刷新时租户上下文不会由前端重新提交，必须以 Refresh Session 中的 tenantId 为准。
        return this.executeInTenant(tenantId, () -> this.issueInTenant(provider, account, client,
            tenantId, request, response, refreshSession, null));
    }

    /**
     * 新登录的最终数据库复查、安全版本读取、会话策略和签发必须处于同一组作用域锁内
     *
     * @param accountType         账号类型
     * @param authenticatedAccount 认证账号信息
     * @param authenticatedClient 认证客户端信息
     * @param tenantId            租户 ID
     * @param request             请求对象
     * @param response            响应对象
     * @return 登录响应参数
     */
    private LoginResp issueNewSession(String accountType, AuthAccount authenticatedAccount,
        ClientResp authenticatedClient, Long tenantId, HttpServletRequest request,
        HttpServletResponse response) {
        AccountProvider provider = accountProviderRegistry.require(accountType);
        AuthAccountId accountId = AccountTypes.toAccountId(accountType, authenticatedAccount
            .getId());
        return refreshTokenService.executeLoginPolicy(accountId.accountType(), accountId.userId(),
            authenticatedClient.getClientId(), tenantId, securityVersion -> {
                LoginState loginState = this.reloadLoginState(provider, authenticatedAccount,
                    authenticatedClient, tenantId);
                // 登录早期的租户校验可能早于认证过程很久；在租户锁内再次读取数据库，保证
                // 租户禁用、过期或套餐变更与新 Session 创建严格串行。
                tenantApi.checkStatus(tenantId);
                String currentAccessToken = StpUtil.getTokenValue();
                String currentRefreshToken = refreshTokenService.resolve(null, request);
                return new LoginAttempt<>(accountId.accountType(), loginState.account().getId(),
                    RefreshClientPolicyMapper.from(loginState.client()), currentAccessToken,
                    currentRefreshToken,
                    () -> this.executeInTenant(tenantId,
                        () -> this.issueInTenant(provider, loginState.account(),
                            loginState.client(), tenantId, request, response, null,
                            securityVersion)));
            });
    }

    private LoginResp issueInTenant(AccountProvider provider, AuthAccount account,
        ClientResp client, Long tenantId, HttpServletRequest request,
        HttpServletResponse response, RefreshSession refreshSession,
        AuthSecurityVersion securityVersion) {
        // 新登录需要创建 Refresh Session；刷新场景传入既有会话，不得再新建
        boolean issueRefreshToken = refreshSession == null;
        String accountType = provider.getAccountType();
        UserContext userContext = provider.buildContext(account, tenantId);
        userContext.setId(account.getId());
        userContext.setUsername(account.getUsername());
        userContext.setNickname(account.getNickname());
        userContext.setAccountType(accountType);
        userContext.setTenantId(tenantId);

        String sessionId = issueRefreshToken ? refreshTokenService.newSessionId()
            : refreshSession.getSessionId();

        RefreshClientPolicy refreshClientPolicy = RefreshClientPolicyMapper.from(client);
        long accessTokenTimeout = this.getEffectiveAccessTokenTimeout(client.getTimeout(),
            issueRefreshToken ? refreshClientPolicy.refreshTokenTimeout()
                : this.remainingSeconds(refreshSession.getExpiresAt()));

        // Sa-Token 只管理短期 Access Token 的生命周期。并发登录、顶人范围和最大登录
        // 数量仅由 Refresh Session 执行，避免两个事实源产生跨端误淘汰。
        SaLoginParameter loginParameter = new SaLoginParameter();
        loginParameter.setActiveTimeout(client.getActiveTimeout());
        loginParameter.setTimeout(accessTokenTimeout);
        loginParameter.setDeviceType(client.getClientType());
        // sid 同时进入 Access Token 和 Refresh Token，用于服务端核对两类凭证是否
        // 属于同一次登录，客户端不能自行指定或覆盖该值。
        loginParameter.setIsConcurrent(true);
        loginParameter.setMaxLoginCount(-1);

        String accessToken = null;
        try {
            // 客户端 ID、客户端类型是单次登录的属性，只写进令牌声明；账号级的用户上下文
            // 写入 SaSession，同一账号多端登录共享，不能携带这两个字段。
            SessionContext sessionContext = new SessionContext(request, tenantId);
            sessionContext.setClientId(client.getClientId());
            sessionContext.setClientType(client.getClientType());
            // SaLoginParameter#setExtraData 会整体替换 extra 数据。必须在同一 Map 中
            // 写入会话声明，否则 sid 会被会话上下文覆盖，后续接口无法关联到
            // Refresh Session 而被错误判定为 401。
            Map<String, Object> claims = new HashMap<>(BeanUtil.beanToMap(sessionContext));
            claims.put(CLIENT_ID, client.getClientId());
            claims.put(AuthSessionConstants.SESSION_ID_CLAIM, sessionId);
            StpUtil.login(AccountTypes.toLoginId(accountType, account.getId()), loginParameter
                .setExtraData(claims));
            // 先保存本次签发的令牌，保证后续任一步骤失败时可以精确清理它。
            accessToken = StpUtil.getTokenValue();
            UserContextHolder.setContext(userContext);

            LoginResp resp = LoginResp.builder()
                .accessToken(accessToken)
                .tokenType("Bearer")
                .expiresIn(accessTokenTimeout)
                .tenantId(TenantContextHolder.isTenantEnabled() ? tenantId : null)
                .build();

            // 新登录创建 Refresh Session。浏览器明文只进入 HttpOnly Cookie；BODY 模式
            // 将明文返回给 App / 微信小程序客户端。
            if (issueRefreshToken) {
                String refreshToken = refreshTokenService.issue(sessionId,
                    new RefreshSessionPrincipalAdapter(userContext, sessionContext),
                    refreshClientPolicy, securityVersion, response);
                resp.setRefreshExpiresIn(refreshClientPolicy.refreshTokenTimeout());
                if (RefreshTokenModeEnum.BODY.equals(refreshClientPolicy.refreshTokenMode())) {
                    resp.setRefreshToken(refreshToken);
                }
            }
            return resp;
        } catch (Exception e) {
            // 登录响应组装、Refresh Session 写入或 Cookie 写入失败时，不能留下孤立的
            // Access Token。覆盖 StpUtil.login 后的所有异常路径，而不只是 Redis 失败。
            if (accessToken != null) {
                try {
                    StpUtil.logoutByTokenValue(accessToken);
                } catch (Exception logoutException) {
                    // 记录清理失败，但保留原始异常，便于调用方得到真实失败原因。
                    log.error("Refresh Session 创建失败后，清理账号 [{}] 的 Access Token 失败",
                        AccountTypes.toLoginId(accountType, account.getId()), logoutException);
                }
            }
            throw e;
        }
    }

    private LoginState reloadLoginState(AccountProvider provider, AuthAccount authenticatedAccount,
        ClientResp authenticatedClient, Long tenantId) {
        ClientResp currentClient = clientService.getByClientId(authenticatedClient.getClientId());
        if (currentClient == null) {
            throw AdminMessages.business("auth.client.notFound");
        }
        AdminMessages.check(
            ObjectUtil.equal(DisEnableStatusEnum.DISABLE, currentClient.getStatus()),
            "auth.client.disabled");
        if (!this.isSameSecurityPolicy(authenticatedClient, currentClient)) {
            throw AdminMessages.business("auth.client.policyChanged");
        }

        AuthAccount currentAccount = provider.reload(authenticatedAccount.getId(), tenantId);
        if (currentAccount == null) {
            throw AdminMessages.business("system.user.notFound");
        }
        if (!Objects.equals(authenticatedAccount.getCredentialVersion(), currentAccount
            .getCredentialVersion())) {
            throw AdminMessages.business("auth.login.credentialsChanged");
        }
        return new LoginState(currentAccount, currentClient);
    }

    private boolean isSameSecurityPolicy(ClientResp expected, ClientResp actual) {
        return Objects.equals(expected.getAccountType(), actual.getAccountType())
            && Objects.equals(expected.getClientType(), actual.getClientType())
            && Objects.equals(expected.getAuthType(), actual.getAuthType())
            && Objects.equals(expected.getActiveTimeout(), actual.getActiveTimeout())
            && Objects.equals(expected.getTimeout(), actual.getTimeout())
            && Objects.equals(expected.getRefreshTokenTimeout(), actual.getRefreshTokenTimeout())
            && Objects.equals(expected.getRefreshTokenMode(), actual.getRefreshTokenMode())
            && Objects.equals(expected.getIsConcurrent(), actual.getIsConcurrent())
            && Objects.equals(expected.getReplacedRange(), actual.getReplacedRange())
            && Objects.equals(expected.getMaxLoginCount(), actual.getMaxLoginCount())
            && Objects.equals(expected.getOverflowLogoutMode(), actual.getOverflowLogoutMode());
    }

    private long getEffectiveAccessTokenTimeout(Long configuredTimeout, long sessionTimeout) {
        if (configuredTimeout == null) {
            throw AdminMessages.business("auth.token.ttlMissing");
        }
        if (configuredTimeout == -1 || configuredTimeout > sessionTimeout) {
            return sessionTimeout;
        }
        return configuredTimeout;
    }

    private long remainingSeconds(long expiresAt) {
        long remainingMillis = expiresAt - System.currentTimeMillis();
        if (remainingMillis <= 0) {
            throw AdminMessages.wrap(RefreshTokenException::unauthorized,
                AdminMessages.business("auth.session.LOGOUT"));
        }
        return remainingMillis / 1000 + (remainingMillis % 1000 == 0 ? 0 : 1);
    }

    private <T> T executeInTenant(Long tenantId, Supplier<T> action) {
        AtomicReference<T> result = new AtomicReference<>();
        TenantUtils.execute(tenantId, () -> result.set(action.get()));
        return result.get();
    }

    private record LoginState(AuthAccount account, ClientResp client) {
    }
}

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

package top.continew.admin.auth.adapter;

import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.service.AuthTokenService;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.support.AccountProviderRegistry;
import top.continew.admin.common.api.auth.AccountProvider;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.service.ClientService;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.model.IssuedAccessToken;
import top.continew.starter.auth.refresh.token.model.RefreshSession;
import top.continew.starter.auth.refresh.token.service.RefreshAccessTokenIssuer;
import top.continew.starter.core.exception.BusinessException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * system 对刷新主体状态和 Access Token 签发的适配实现
 *
 * @author luoqiz
 * @author KAI
 * @since 4.2.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RefreshAccessTokenIssuerImpl implements RefreshAccessTokenIssuer {

    private final AuthTokenService authTokenService;
    private final ClientService clientService;
    private final TenantApi tenantApi;
    private final AccountProviderRegistry accountProviderRegistry;
    private final SessionActivityService sessionActivityService;

    @Override
    public IssuedAccessToken issue(RefreshSession session, HttpServletRequest request,
        HttpServletResponse response) {
        ClientResp client = clientService.getByClientId(session.getClientId());
        if (client == null || DisEnableStatusEnum.DISABLE.equals(client.getStatus())) {
            throw AdminMessages.wrap(RefreshTokenException::unauthorized,
                AdminMessages.business("auth.session.LOGOUT"));
        }
        this.checkIdleTimeout(session, client);
        try {
            tenantApi.checkStatus(session.getTenantId());
        } catch (BusinessException e) {
            throw AdminMessages.wrap(RefreshTokenException::unauthorized, e);
        }
        String accountType = AccountTypes.normalize(session.getAccountType());
        // 会话只能由其账号类型对应的客户端刷新；账号类型已被改配时旧会话本应已被撤销，这里兜底
        AccountProvider provider = AccountTypes.normalize(client.getAccountType())
            .equals(accountType) ? accountProviderRegistry.get(accountType) : null;
        if (provider == null) {
            log.warn("会话账号类型与客户端不符或没有对应的 AccountProvider，撤销登录：sessionId={}，accountType={}",
                session.getSessionId(), accountType);
            throw AdminMessages.wrap(RefreshTokenException::unauthorized,
                AdminMessages.business("auth.session.LOGOUT"));
        }
        AuthAccount account = this.reloadAccount(provider, session);
        if (account == null || StrUtil.isBlank(account.getUsername())) {
            throw AdminMessages.wrap(RefreshTokenException::unauthorized,
                AdminMessages.business("auth.session.LOGOUT"));
        }
        LoginResp resp = authTokenService.issueAccessToken(accountType, account, client, session
            .getTenantId(), session, request, response);
        return new IssuedAccessToken(resp.getAccessToken(), resp.getExpiresIn(),
            resp.getTenantId());
    }

    /**
     * 重新加载会话所属账号并复查状态，账号不可用时抛 401 撤销会话
     *
     * @param provider 账号体系
     * @param session  登录会话
     * @return 账号快照，账号不存在时为 {@code null}
     */
    private AuthAccount reloadAccount(AccountProvider provider, RefreshSession session) {
        try {
            return provider.reload(session.getUserId(), session.getTenantId());
        } catch (BusinessException e) {
            throw AdminMessages.wrap(RefreshTokenException::unauthorized, e);
        }
    }

    /**
     * 检查会话是否已闲置超时，命中抛 401，由刷新流程撤销整个会话（拦截器只拒绝当次请求）。
     *
     * @param session 登录会话
     * @param client  客户端
     */
    private void checkIdleTimeout(RefreshSession session, ClientResp client) {
        long idleTimeoutSeconds = ObjectUtil.defaultIfNull(client.getRefreshTokenIdleTimeout(), 0L);
        if (idleTimeoutSeconds <= 0) {
            return;
        }
        Long lastActive = sessionActivityService.getLastActiveTime(session.getSessionId());
        // 没有活跃记录按创建时间兜底：轮换已改写 lastRefreshAt，用它会让闲置判定永远不成立。
        long baseTime = lastActive == null ? session.getCreatedAt() : lastActive;
        long idleMillis = System.currentTimeMillis() - baseTime;
        if (idleMillis > idleTimeoutSeconds * 1000) {
            log.info("会话闲置超时，撤销登录：sessionId={}，userId={}，闲置时长={}秒，闲置阈值={}秒",
                session.getSessionId(), session.getUserId(), idleMillis / 1000, idleTimeoutSeconds);
            throw AdminMessages.wrap(RefreshTokenException::unauthorized,
                AdminMessages.business("auth.session.idle"));
        }
    }
}

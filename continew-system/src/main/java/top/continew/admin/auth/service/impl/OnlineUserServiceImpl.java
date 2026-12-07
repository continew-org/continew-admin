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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Service;
import top.continew.admin.auth.config.OnlineUserProperties;
import top.continew.admin.auth.model.SessionPresence;
import top.continew.admin.auth.model.query.OnlineUserQuery;
import top.continew.admin.auth.model.resp.OnlineUserResp;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.service.SessionPresenceResolver;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.auth.refresh.token.model.SessionView;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 在线用户业务实现
 *
 * @author Charles7c
 * @author KAI
 * @since 1.0.0
 */
@Service
public class OnlineUserServiceImpl implements OnlineUserService {

    private final SessionInvalidationService sessionInvalidationService;
    private final SessionQueryService sessionQueryService;
    private final SessionPresenceResolver presenceResolver;

    public OnlineUserServiceImpl(SessionInvalidationService sessionInvalidationService,
        SessionQueryService sessionQueryService, SessionActivityService sessionActivityService,
        ClientPolicyCache clientPolicyCache, OnlineUserProperties onlineUserProperties) {
        this.sessionInvalidationService = sessionInvalidationService;
        this.sessionQueryService = sessionQueryService;
        // 活跃、在线与闲置的派生口径收敛在 SessionPresenceResolver，与个人登录设备复用同一实现。
        this.presenceResolver = new SessionPresenceResolver(sessionActivityService,
            clientPolicyCache, onlineUserProperties);
    }

    @Override
    public PageResp<OnlineUserResp> page(OnlineUserQuery query, PageQuery pageQuery) {
        List<OnlineUserResp> onlineUsers = this.list(query);
        return PageResp.build(pageQuery.getPage(), pageQuery.getSize(), onlineUsers);
    }

    @Override
    public List<OnlineUserResp> list(OnlineUserQuery query) {
        List<OnlineUserResp> onlineUsers = new ArrayList<>();
        Long tenantId = TenantContextHolder.isTenantEnabled() && !UserContextHolder.isSuperAdmin()
            ? TenantContextHolder.getTenantId()
            : null;
        long now = System.currentTimeMillis();
        // Refresh Session 才是可恢复登录态的事实源。Access Token 即使已经自然过期，
        // 只要长期会话仍有效，管理员就必须能够看到并撤销该设备登录。
        List<SessionView> sessions = sessionQueryService.listSessions(tenantId).stream()
            // 只有绝对有效期到期才隐藏：此时会话确实不可用。闲置超时的会话要等到下一次请求
            // （刷新时判定并撤销）才消失，在此之前它仍占用登录名额，必须继续展示，否则管理员
            // 既看不到、也没法强退这台还没被回收的设备。
            .filter(session -> session.getExpiresAt() > now)
            .filter(session -> this.isMatch(query, session, DateUtil.date(session.getCreatedAt())
                .toLocalDateTime()))
            .toList();
        Map<String, SessionPresence> presenceBySessionId = presenceResolver.resolve(sessions);
        for (SessionView session : sessions) {
            SessionPresence presence = presenceBySessionId.get(session.getSessionId());
            if (query.getOnline() != null && query.getOnline() != presence.online()) {
                continue;
            }
            OnlineUserResp resp = new OnlineUserResp();
            resp.setId(session.getUserId());
            resp.setSessionId(session.getSessionId());
            resp.setUsername(session.getUsername());
            resp.setNickname(session.getNickname());
            resp.setClientType(session.getClientType());
            resp.setClientId(session.getClientId());
            resp.setIp(session.getIp());
            resp.setAddress(session.getAddress());
            resp.setBrowser(session.getBrowser());
            resp.setOs(session.getOs());
            resp.setLoginTime(DateUtil.date(session.getCreatedAt()).toLocalDateTime());
            resp
                .setLastRefreshTime(DateUtil.date(session.getLastRefreshAt()).toLocalDateTime());
            resp.setLastActiveTime(DateUtil.date(presence.lastActiveTime()).toLocalDateTime());
            resp.setActiveTimeExact(presence.activeTimeExact());
            resp.setSessionExpireTime(DateUtil.date(session.getExpiresAt()).toLocalDateTime());
            // 没有活跃记录时不给出「预计失效」：前端此时回落到会话的绝对到期时间。
            resp.setIdleExpireTime(presence.idleExpireAt() == null
                ? null
                : DateUtil.date(presence.idleExpireAt()).toLocalDateTime());
            resp.setIdleExpired(presence.idleExpired());
            resp.setOnline(presence.online());
            onlineUsers.add(resp);
        }
        // 登录时间可能缺失，排序必须空值安全。
        CollUtil.sort(onlineUsers, Comparator.comparing(OnlineUserResp::getLoginTime, Comparator
            .nullsFirst(Comparator.naturalOrder())).reversed());
        return onlineUsers;
    }

    @Override
    public void kickOut(Long userId) {
        // 认证会话在事务提交后统一失效；Access Token 校验会立即拒绝已失效会话。
        sessionInvalidationService.invalidateUser(userId);
    }

    /**
     * 是否匹配查询条件
     *
     * @param query     查询条件
     * @param session   登录会话
     * @param loginTime 登录时间
     * @return 是否匹配
     */
    private boolean isMatch(OnlineUserQuery query, SessionView session,
        LocalDateTime loginTime) {
        if (query.getUserId() != null
            && !Objects.equals(query.getUserId(), session.getUserId())) {
            return false;
        }
        return this.isMatchNickname(query.getNickname(), session)
            && this.isMatchClientId(query.getClientId(), session.getClientId())
            && this.isMatchLoginTime(query.getLoginTime(), loginTime);
    }

    /**
     * 是否匹配昵称或用户名
     *
     * @param nickname 昵称或用户名
     * @param session  登录会话
     * @return 是否匹配昵称或用户名
     */
    private boolean isMatchNickname(String nickname, SessionView session) {
        if (StrUtil.isBlank(nickname)) {
            return true;
        }
        return StrUtil.contains(session.getUsername(), nickname)
            || StrUtil.contains(session.getNickname(), nickname);
    }

    /**
     * 是否匹配客户端 ID
     *
     * @param clientId       客户端 ID
     * @param userClientId   令牌对应的客户端 ID
     * @return 是否匹配客户端 ID
     */
    private boolean isMatchClientId(String clientId, String userClientId) {
        if (StrUtil.isBlank(clientId)) {
            return true;
        }
        return Objects.equals(userClientId, clientId);
    }

    /**
     * 是否匹配登录时间
     *
     * @param loginTimes 登录时间列表
     * @param loginTime     登录时间
     * @return 是否匹配登录时间
     */
    private boolean isMatchLoginTime(List<LocalDateTime> loginTimes, LocalDateTime loginTime) {
        if (CollUtil.isEmpty(loginTimes)) {
            return true;
        }
        // 查询参数来自外部请求，必须防御只传一个时间点或空边界。
        if (loginTime == null || loginTimes.size() < 2 || loginTimes.get(0) == null
            || loginTimes.get(1) == null) {
            return false;
        }
        return loginTime.isAfter(loginTimes.get(0)) && loginTime.isBefore(loginTimes.get(1));
    }

}

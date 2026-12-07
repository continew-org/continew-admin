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

import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.auth.model.SessionPresence;
import top.continew.admin.auth.model.resp.MySessionResp;
import top.continew.admin.auth.service.MySessionService;
import top.continew.admin.auth.service.SessionPresenceResolver;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.starter.auth.refresh.token.model.SessionView;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 个人登录设备业务实现
 *
 * @author KAI
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class MySessionServiceImpl implements MySessionService {

    private final SessionQueryService sessionQueryService;
    private final SessionInvalidationService sessionInvalidationService;
    private final SessionPresenceResolver sessionPresenceResolver;

    @Override
    public List<MySessionResp> list(String accountType, Long userId, String currentSessionId) {
        long now = System.currentTimeMillis();
        // 与在线用户同一口径：绝对有效期到期的会话不再可用，直接隐藏。
        List<SessionView> sessions = this.listValidSessions(accountType, userId, now);
        Map<String, SessionPresence> presenceBySessionId = sessionPresenceResolver
            .resolve(sessions);
        return sessions.stream().map(session -> {
            SessionPresence presence = presenceBySessionId.get(session.getSessionId());
            MySessionResp resp = new MySessionResp();
            resp.setSessionId(session.getSessionId());
            resp.setAccountType(AccountTypes.normalize(session.getAccountType()));
            resp.setCurrent(Objects.equals(session.getSessionId(), currentSessionId));
            resp.setClientId(session.getClientId());
            resp.setClientType(session.getClientType());
            resp.setIp(session.getIp());
            resp.setAddress(session.getAddress());
            resp.setBrowser(session.getBrowser());
            resp.setOs(session.getOs());
            resp.setLoginTime(toLocalDateTime(session.getCreatedAt()));
            resp.setLastActiveTime(toLocalDateTime(presence.lastActiveTime()));
            resp.setActiveTimeExact(presence.activeTimeExact());
            resp.setSessionExpireTime(toLocalDateTime(session.getExpiresAt()));
            resp.setOnline(presence.online());
            resp.setIdleExpired(presence.idleExpired());
            return resp;
        }).toList();
    }

    @Override
    public void revoke(String accountType, Long userId, String sessionId,
        String currentSessionId) {
        AdminMessages.check(Objects.equals(sessionId, currentSessionId),
            "auth.session.currentKick");
        this.revokeOwnedSession(accountType, userId, sessionId);
    }

    @Override
    public int revokeOthers(String accountType, Long userId, String currentSessionId) {
        List<SessionView> sessions = this.listValidSessions(accountType, userId, System
            .currentTimeMillis());
        int count = 0;
        for (SessionView session : sessions) {
            if (Objects.equals(session.getSessionId(), currentSessionId)) {
                continue;
            }
            sessionInvalidationService.revokeSession(session.getSessionId());
            count++;
        }
        return count;
    }

    /**
     * 复查归属后下线会话
     *
     * <p>不存在、已过期或不属于当前账号的会话统一按「不存在」处理，
     * 不暴露他人会话是否真实存在。账号类型不同、主键相同的会话同样不属于当前账号。</p>
     *
     * @param accountType 账号类型
     * @param userId    账号 ID
     * @param sessionId 待下线的登录会话 ID
     */
    private void revokeOwnedSession(String accountType, Long userId, String sessionId) {
        SessionView session = StrUtil.isBlank(sessionId) ? null : sessionQueryService
            .getSession(sessionId);
        boolean owned = session != null && Objects.equals(session.getAccountType(), AccountTypes
            .toStarterType(accountType)) && Objects.equals(session.getUserId(), userId);
        AdminMessages.check(!owned, "auth.session.notFound");
        // Session 是登录态的权威记录；删除后该设备的全部 Access/Refresh Token 都失效。
        sessionInvalidationService.revokeSession(sessionId);
    }

    /**
     * 查询当前账号仍在绝对有效期内的会话
     *
     * @param accountType 账号类型
     * @param userId 账号 ID
     * @param now    当前时刻（epoch 毫秒）
     * @return 会话列表，按登录时间倒序
     */
    private List<SessionView> listValidSessions(String accountType, Long userId, long now) {
        return sessionQueryService.listSessionsByUser(AccountTypes.toStarterType(accountType),
            userId).stream()
            .filter(session -> session.getExpiresAt() > now)
            .sorted(Comparator.comparing(SessionView::getCreatedAt).reversed())
            .toList();
    }

    /**
     * 按业务时区换算会话时刻，与登录时间等其他业务时间一致，不受 JVM 默认时区影响
     *
     * @param epochMilli 时刻（epoch 毫秒）
     * @return 业务时区的本地时间
     */
    private static LocalDateTime toLocalDateTime(long epochMilli) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMilli),
            GlobalConstants.DEFAULT_ZONE_ID);
    }
}

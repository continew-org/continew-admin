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

package top.continew.admin.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.config.OnlineUserProperties;
import top.continew.admin.auth.model.SessionPresence;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.starter.auth.refresh.token.model.SessionView;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 会话在线与闲置派生
 *
 * <p>在线用户列表与个人登录设备共用同一口径，改动必须同时作用于两侧。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class SessionPresenceResolver {

    private final SessionActivityService sessionActivityService;
    private final ClientPolicyCache clientPolicyCache;
    private final OnlineUserProperties onlineUserProperties;

    /**
     * 批量派生会话的活跃时间、在线与闲置状态
     *
     * @param sessions 会话列表
     * @return 会话 ID 与派生结果的映射
     */
    public Map<String, SessionPresence> resolve(List<SessionView> sessions) {
        long now = System.currentTimeMillis();
        Map<String, Long> lastActiveTimeBySessionId = sessionActivityService
            .getLastActiveTimes(sessions.stream().map(SessionView::getSessionId).toList());
        Map<String, ClientPolicyCache.ClientPolicy> policyByClientId = clientPolicyCache.all();
        long presenceWindowMillis = onlineUserProperties.getPresenceWindow().toMillis();
        return sessions.stream().collect(Collectors.toMap(SessionView::getSessionId,
            session -> this.resolveOne(session,
                lastActiveTimeBySessionId.get(session.getSessionId()), policyByClientId,
                presenceWindowMillis, now)));
    }

    private SessionPresence resolveOne(SessionView session, Long recordedActiveTime,
        Map<String, ClientPolicyCache.ClientPolicy> policyByClientId, long presenceWindowMillis,
        long now) {
        // 没有活跃记录时按最近刷新时间推算，并标记为估算值：不能当作「从未活跃」。
        long lastActiveTime = recordedActiveTime == null
            ? session.getLastRefreshAt()
            : recordedActiveTime;
        final long idleTimeoutMillis = policyByClientId
            .getOrDefault(session.getClientId(), ClientPolicyCache.ClientPolicy.DEFAULT)
            .idleTimeoutSeconds() * 1000;
        // 没有活跃记录时不判「已闲置」：此时时间是按最近刷新推算出来的，断言过期会误标；
        // 与拦截器、刷新兜底两处「无记录不判定」的口径保持一致。
        final boolean hasActiveRecord = recordedActiveTime != null;
        final boolean idleExpired = hasActiveRecord && idleTimeoutMillis > 0
            && now - lastActiveTime > idleTimeoutMillis;
        // 已经闲置超时的会话不再计入在线：闲置阈值可能比在线展示窗口还短，
        // 若只按活跃时间判断，会出现「闲置超时待失效」和「在线」同时成立的矛盾展示。
        boolean online = !idleExpired && now - lastActiveTime <= presenceWindowMillis;
        // 没有活跃记录时不给出「预计失效」：时间本身是推算的，算出来的阈值时刻可能已过去，
        // 会让人误以为这台设备马上要掉线。
        Long idleExpireAt = hasActiveRecord && idleTimeoutMillis > 0
            ? lastActiveTime + idleTimeoutMillis
            : null;
        return new SessionPresence(session.getSessionId(), lastActiveTime, hasActiveRecord,
            idleExpireAt, idleExpired, online);
    }
}

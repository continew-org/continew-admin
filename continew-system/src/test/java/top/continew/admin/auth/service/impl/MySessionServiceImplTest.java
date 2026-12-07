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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import top.continew.admin.auth.model.SessionPresence;
import top.continew.admin.auth.model.resp.MySessionResp;
import top.continew.admin.auth.service.SessionPresenceResolver;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.starter.auth.refresh.token.model.RefreshSession;
import top.continew.starter.auth.refresh.token.model.SessionView;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.core.exception.BusinessException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.stream.Collectors;

/**
 * 个人登录设备业务测试
 *
 * <p>覆盖有效期过滤与登录时间倒序、当前会话标记、下线归属复查与「下线其他设备」的范围与计数。
 * 全部为纯单元测试：会话查询、失效与派生口径用 Mockito 模拟，不依赖 Spring 上下文。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
class MySessionServiceImplTest {

    private static final long USER_ID = 1L;
    private static final String SYS_USER = "SYS_USER";
    private static final String MEMBER = "MEMBER";
    private static final String CURRENT_SESSION_ID = "session-current";

    private SessionQueryService sessionQueryService;
    private SessionInvalidationService sessionInvalidationService;
    private SessionPresenceResolver sessionPresenceResolver;
    private MySessionServiceImpl mySessionService;

    private static long now() {
        return System.currentTimeMillis();
    }

    @BeforeEach
    void setUp() {
        sessionQueryService = mock(SessionQueryService.class);
        sessionInvalidationService = mock(SessionInvalidationService.class);
        sessionPresenceResolver = mock(SessionPresenceResolver.class);
        mySessionService = new MySessionServiceImpl(sessionQueryService,
            sessionInvalidationService, sessionPresenceResolver);
    }

    @Test
    void shouldListOnlyValidSessionsSortedByLoginTimeDescWithCurrentMarked() {
        SessionView older = session("session-old", now() - 120_000L, now() + 3_600_000L);
        SessionView newer = session(CURRENT_SESSION_ID, now() - 60_000L, now() + 3_600_000L);
        SessionView expired = session("session-expired", now() - 30_000L, now() - 1);
        when(sessionQueryService.listSessionsByUser(null, USER_ID)).thenReturn(List.of(older, newer,
            expired));
        when(sessionPresenceResolver.resolve(any())).thenAnswer(invocation -> presenceFor(
            invocation.getArgument(0)));

        List<MySessionResp> result = mySessionService.list(SYS_USER, USER_ID, CURRENT_SESSION_ID);

        assertEquals(2, result.size());
        assertEquals(SYS_USER, result.get(0).getAccountType());
        assertEquals(CURRENT_SESSION_ID, result.get(0).getSessionId());
        assertTrue(result.get(0).getCurrent());
        assertEquals("session-old", result.get(1).getSessionId());
        assertFalse(result.get(1).getCurrent());
        // 在线与闲置口径完全取自派生结果，不重新计算
        assertTrue(result.get(0).getOnline());
        assertFalse(result.get(0).getActiveTimeExact());
    }

    @Test
    void shouldListSessionsOfTheGivenAccountTypeOnly() {
        SessionView member = memberSession("session-member", now() - 60_000L,
            now() + 3_600_000L);
        when(sessionQueryService.listSessionsByUser(MEMBER, USER_ID)).thenReturn(List.of(member));
        when(sessionPresenceResolver.resolve(any())).thenAnswer(invocation -> presenceFor(
            invocation.getArgument(0)));

        List<MySessionResp> result = mySessionService.list(MEMBER, USER_ID, "session-member");

        assertEquals(1, result.size());
        assertEquals(MEMBER, result.get(0).getAccountType());
        verify(sessionQueryService, never()).listSessionsByUser(null, USER_ID);
    }

    @Test
    void shouldNotRevokeSessionOfAnotherAccountTypeWithTheSameUserId() {
        SessionView member = memberSession("session-member", now() - 60_000L,
            now() + 3_600_000L);
        when(sessionQueryService.getSession("session-member")).thenReturn(member);

        // 系统用户 1 与会员 1 主键相同，但会话归属不同
        assertThrows(BusinessException.class,
            () -> mySessionService.revoke(SYS_USER, USER_ID, "session-member",
                CURRENT_SESSION_ID));
        verify(sessionInvalidationService, never()).revokeSession(any());

        mySessionService.revoke(MEMBER, USER_ID, "session-member", CURRENT_SESSION_ID);
        verify(sessionInvalidationService).revokeSession("session-member");
    }

    @Test
    void shouldRevokeOthersWithinTheGivenAccountTypeOnly() {
        SessionView current = memberSession(CURRENT_SESSION_ID, now() - 60_000L,
            now() + 3_600_000L);
        SessionView other = memberSession("session-a", now() - 120_000L, now() + 3_600_000L);
        when(sessionQueryService.listSessionsByUser(MEMBER, USER_ID)).thenReturn(List.of(current,
            other));

        int count = mySessionService.revokeOthers(MEMBER, USER_ID, CURRENT_SESSION_ID);

        assertEquals(1, count);
        verify(sessionInvalidationService).revokeSession("session-a");
        verify(sessionQueryService, never()).listSessionsByUser(null, USER_ID);
    }

    @Test
    void shouldRejectRevokingCurrentSession() {
        BusinessException exception = assertThrows(BusinessException.class,
            () -> mySessionService.revoke(SYS_USER, USER_ID, CURRENT_SESSION_ID,
                CURRENT_SESSION_ID));
        assertEquals("不能下线当前设备", exception.getMessage());

        verify(sessionInvalidationService, never()).revokeSession(any());
    }

    @Test
    void shouldRevokeOwnedSession() {
        SessionView target = session("session-other", now() - 60_000L, now() + 3_600_000L);
        when(sessionQueryService.getSession("session-other")).thenReturn(target);

        mySessionService.revoke(SYS_USER, USER_ID, "session-other", CURRENT_SESSION_ID);

        verify(sessionInvalidationService).revokeSession("session-other");
    }

    @Test
    void shouldTreatForeignOrMissingSessionAsNotFound() {
        SessionView foreign = session("session-foreign", now() - 60_000L, now() + 3_600_000L);
        when(sessionQueryService.getSession("session-foreign")).thenReturn(foreignOf(foreign, 2L));
        when(sessionQueryService.getSession("session-missing")).thenReturn(null);

        // 他人会话与缺失会话统一报「不存在」，不泄露会话是否真实存在
        BusinessException foreignError = assertThrows(BusinessException.class,
            () -> mySessionService.revoke(SYS_USER, USER_ID, "session-foreign",
                CURRENT_SESSION_ID));
        BusinessException missingError = assertThrows(BusinessException.class,
            () -> mySessionService.revoke(SYS_USER, USER_ID, "session-missing",
                CURRENT_SESSION_ID));
        assertEquals("登录会话不存在", foreignError.getMessage());
        assertEquals(missingError.getMessage(), foreignError.getMessage());
        verify(sessionInvalidationService, never()).revokeSession(any());
    }

    @Test
    void shouldConvertTimesInBusinessZoneRegardlessOfJvmDefault() {
        long createdAt = now() - 60_000L;
        long expiresAt = now() + 3_600_000L;
        when(sessionQueryService.listSessionsByUser(null, USER_ID)).thenReturn(List.of(session(
            CURRENT_SESSION_ID, createdAt, expiresAt)));
        when(sessionPresenceResolver.resolve(any())).thenAnswer(invocation -> presenceFor(
            invocation.getArgument(0)));
        TimeZone original = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        try {
            MySessionResp resp = mySessionService.list(SYS_USER, USER_ID, CURRENT_SESSION_ID)
                .get(0);

            assertEquals(LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt),
                GlobalConstants.DEFAULT_ZONE_ID), resp.getLoginTime());
            assertEquals(LocalDateTime.ofInstant(Instant.ofEpochMilli(expiresAt),
                GlobalConstants.DEFAULT_ZONE_ID), resp.getSessionExpireTime());
        } finally {
            TimeZone.setDefault(original);
        }
    }

    @Test
    void shouldRevokeOthersExceptCurrentAndReturnCount() {
        SessionView current = session(CURRENT_SESSION_ID, now() - 60_000L, now() + 3_600_000L);
        SessionView first = session("session-a", now() - 120_000L, now() + 3_600_000L);
        SessionView second = session("session-b", now() - 180_000L, now() + 3_600_000L);
        SessionView expired = session("session-expired", now() - 30_000L, now() - 1);
        when(sessionQueryService.listSessionsByUser(null, USER_ID))
            .thenReturn(List.of(current, first,
                second, expired));

        int count = mySessionService.revokeOthers(SYS_USER, USER_ID, CURRENT_SESSION_ID);

        assertEquals(2, count);
        verify(sessionInvalidationService).revokeSession("session-a");
        verify(sessionInvalidationService).revokeSession("session-b");
        verify(sessionInvalidationService, never()).revokeSession(CURRENT_SESSION_ID);
        verify(sessionInvalidationService, never()).revokeSession("session-expired");
    }

    private static Map<String, SessionPresence> presenceFor(List<SessionView> sessions) {
        return sessions.stream().collect(Collectors.toMap(
            SessionView::getSessionId, session -> new SessionPresence(session.getSessionId(),
                now() - 10_000L, false, null, false, true)));
    }

    private static SessionView foreignOf(SessionView base, Long userId) {
        RefreshSession foreign = new RefreshSession();
        foreign.setSessionId(base.getSessionId());
        foreign.setUserId(userId);
        foreign.setClientId(base.getClientId());
        foreign.setClientType(base.getClientType());
        foreign.setCreatedAt(base.getCreatedAt());
        foreign.setLastRefreshAt(base.getLastRefreshAt());
        foreign.setExpiresAt(base.getExpiresAt());
        return SessionView.from(foreign);
    }

    private static SessionView memberSession(String sessionId, long createdAt, long expiresAt) {
        RefreshSession refreshSession = new RefreshSession();
        refreshSession.setSessionId(sessionId);
        refreshSession.setAccountType(MEMBER);
        refreshSession.setUserId(USER_ID);
        refreshSession.setClientType("APP");
        refreshSession.setClientId("client-app");
        refreshSession.setCreatedAt(createdAt);
        refreshSession.setLastRefreshAt(createdAt);
        refreshSession.setExpiresAt(expiresAt);
        return SessionView.from(refreshSession);
    }

    private static SessionView session(String sessionId, long createdAt, long expiresAt) {
        RefreshSession refreshSession = new RefreshSession();
        refreshSession.setSessionId(sessionId);
        refreshSession.setUserId(USER_ID);
        refreshSession.setUsername("tester");
        refreshSession.setNickname("Tester");
        refreshSession.setClientType("PC");
        refreshSession.setClientId("client-pc");
        refreshSession.setCreatedAt(createdAt);
        refreshSession.setLastRefreshAt(createdAt);
        refreshSession.setExpiresAt(expiresAt);
        refreshSession.setIp("127.0.0.1");
        return SessionView.from(refreshSession);
    }
}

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

package top.continew.admin.auth.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.auth.model.query.OnlineUserQuery;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.auth.refresh.token.model.RefreshSession;
import top.continew.starter.auth.refresh.token.model.SessionView;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContext;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.util.List;

/**
 * 在线用户控制器强退边界测试。
 *
 * <p>覆盖强退自己、目标会话不存在、普通管理员跨租户强退被拒绝且不撤销会话，以及同租户
 * 管理员与超级管理员跨租户强退成功的对照路径。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class OnlineUserControllerTest {

    private static final String CURRENT_SESSION_ID = "current-session";
    private static final String TARGET_SESSION_ID = "target-session";
    private static final Long TENANT_ID = 9L;

    private OnlineUserService onlineUserService;
    private SessionInvalidationService sessionInvalidationService;
    private SessionQueryService sessionQueryService;
    private OnlineUserController controller;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<UserContextHolder> userContextHolder;
    private MockedStatic<TenantContextHolder> tenantContextHolder;

    @BeforeEach
    void setUp() {
        onlineUserService = mock(OnlineUserService.class);
        sessionInvalidationService = mock(SessionInvalidationService.class);
        sessionQueryService = mock(SessionQueryService.class);
        controller = new OnlineUserController(onlineUserService, sessionInvalidationService,
            sessionQueryService);
        stpUtil = mockStatic(StpUtil.class);
        stpUtil.when(StpUtil::getTokenValue).thenReturn("current-token");
        stpUtil.when(() -> StpUtil.getExtra("current-token", AuthSessionConstants.SESSION_ID_CLAIM))
            .thenReturn(CURRENT_SESSION_ID);
        userContextHolder = mockStatic(UserContextHolder.class);
        tenantContextHolder = mockStatic(TenantContextHolder.class);
        tenantContextHolder.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
        TenantContext tenantContext = new TenantContext();
        tenantContext.setTenantId(TENANT_ID);
        tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        tenantContextHolder.close();
        userContextHolder.close();
        stpUtil.close();
    }

    @Test
    void pageShouldDelegateToService() {
        OnlineUserQuery query = new OnlineUserQuery();
        PageQuery pageQuery = new PageQuery();
        PageResp<?> expected = PageResp.build(1, 10, List.of());
        when(onlineUserService.page(query, pageQuery)).thenReturn((PageResp) expected);

        controller.page(query, pageQuery);

        verify(onlineUserService).page(query, pageQuery);
    }

    @Test
    void kickoutShouldRejectSelfWithoutRevokingSession() {
        assertThatThrownBy(() -> controller.kickout(CURRENT_SESSION_ID))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("不能强退自己");
        verify(sessionInvalidationService, never()).revokeSession(anyString());
    }

    @Test
    void kickoutShouldRejectMissingSessionWithoutRevoking() {
        when(sessionQueryService.getSession(TARGET_SESSION_ID)).thenReturn(null);

        assertThatThrownBy(() -> controller.kickout(TARGET_SESSION_ID))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("登录会话不存在");
        verify(sessionInvalidationService, never()).revokeSession(anyString());
    }

    @Test
    void kickoutShouldRejectCrossTenantSessionForNonSuperAdmin() {
        when(sessionQueryService.getSession(TARGET_SESSION_ID))
            .thenReturn(session("other-session", 8L));
        userContextHolder.when(UserContextHolder::isSuperAdmin).thenReturn(false);

        assertThatThrownBy(() -> controller.kickout(TARGET_SESSION_ID))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("您当前没有操作该租户登录会话的权限");
        verify(sessionInvalidationService, never()).revokeSession(anyString());
    }

    @Test
    void kickoutShouldRevokeSameTenantSessionForNonSuperAdmin() {
        when(sessionQueryService.getSession(TARGET_SESSION_ID))
            .thenReturn(session("same-tenant-session", TENANT_ID));
        userContextHolder.when(UserContextHolder::isSuperAdmin).thenReturn(false);

        controller.kickout(TARGET_SESSION_ID);

        verify(sessionInvalidationService).revokeSession(TARGET_SESSION_ID);
    }

    @Test
    void kickoutShouldAllowCrossTenantSessionForSuperAdmin() {
        when(sessionQueryService.getSession(TARGET_SESSION_ID))
            .thenReturn(session("other-session", 8L));
        userContextHolder.when(UserContextHolder::isSuperAdmin).thenReturn(true);

        controller.kickout(TARGET_SESSION_ID);

        verify(sessionInvalidationService).revokeSession(TARGET_SESSION_ID);
    }

    private SessionView session(String sessionId, Long tenantId) {
        RefreshSession refreshSession = new RefreshSession();
        refreshSession.setSessionId(sessionId);
        refreshSession.setUserId(99L);
        refreshSession.setTenantId(tenantId);
        refreshSession.setExpiresAt(System.currentTimeMillis() + 3_600_000L);
        return SessionView.from(refreshSession);
    }
}

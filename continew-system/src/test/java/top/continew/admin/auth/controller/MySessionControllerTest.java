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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import top.continew.admin.auth.model.resp.MySessionResp;
import top.continew.admin.auth.service.MySessionService;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;

import java.util.List;

/**
 * 个人登录设备 API 测试
 *
 * <p>验证三个入口都按当前登录用户与当前 Access Token 的会话声明取参后委托业务层；
 * 归属复查与下线范围由 {@code MySessionServiceImplTest} 覆盖，未登录拦截由全局认证拦截器保证。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
class MySessionControllerTest {

    private static final long USER_ID = 1L;
    private static final String CURRENT_SESSION_ID = "session-current";

    private MySessionService mySessionService;
    private MySessionController controller;

    @BeforeEach
    void setUp() {
        mySessionService = mock(MySessionService.class);
        controller = new MySessionController(mySessionService);
    }

    @AfterEach
    void tearDown() {
        UserContextHolder.clearContext();
    }

    @Test
    void shouldListWithCurrentUserAndSession() {
        try (MockedStatic<StpUtil> ignored = mockStpUtil()) {
            setUserContext();
            MySessionResp resp = new MySessionResp();
            resp.setSessionId(CURRENT_SESSION_ID);
            resp.setCurrent(true);
            when(mySessionService.list("SYS_USER", USER_ID, CURRENT_SESSION_ID))
                .thenReturn(List.of(resp));

            List<MySessionResp> result = controller.list();

            assertEquals(1, result.size());
            verify(mySessionService).list("SYS_USER", USER_ID, CURRENT_SESSION_ID);
        }
    }

    @Test
    void shouldRevokeWithCurrentUserAndSession() {
        try (MockedStatic<StpUtil> ignored = mockStpUtil()) {
            setUserContext();

            controller.revoke("session-other");

            verify(mySessionService).revoke("SYS_USER", USER_ID, "session-other",
                CURRENT_SESSION_ID);
        }
    }

    @Test
    void shouldRevokeOthersWithCurrentUserAndSession() {
        try (MockedStatic<StpUtil> ignored = mockStpUtil()) {
            setUserContext();
            when(mySessionService.revokeOthers("SYS_USER", USER_ID, CURRENT_SESSION_ID))
                .thenReturn(2);

            assertEquals(2, controller.revokeOthers());
            verify(mySessionService).revokeOthers("SYS_USER", USER_ID, CURRENT_SESSION_ID);
        }
    }

    @Test
    void shouldPassTheAccountTypeOfTheCurrentLogin() {
        try (MockedStatic<StpUtil> ignored = mockStpUtil("MEMBER-" + USER_ID)) {
            UserContext context = new UserContext();
            context.setId(USER_ID);
            context.setAccountType("MEMBER");
            UserContextHolder.setContext(context, false);
            when(mySessionService.list("MEMBER", USER_ID, CURRENT_SESSION_ID)).thenReturn(
                List.of());

            controller.list();
            controller.revoke("session-other");

            verify(mySessionService).list("MEMBER", USER_ID, CURRENT_SESSION_ID);
            verify(mySessionService).revoke("MEMBER", USER_ID, "session-other",
                CURRENT_SESSION_ID);
        }
    }

    private static MockedStatic<StpUtil> mockStpUtil() {
        return mockStpUtil(USER_ID);
    }

    private static MockedStatic<StpUtil> mockStpUtil(Object loginId) {
        MockedStatic<StpUtil> stp = Mockito.mockStatic(StpUtil.class);
        stp.when(StpUtil::getTokenValue).thenReturn("bearer");
        stp.when(() -> StpUtil.getExtra("bearer", AuthSessionConstants.SESSION_ID_CLAIM))
            .thenReturn(CURRENT_SESSION_ID);
        // setContext(isUpdate=false) 会比对当前登录态，纯单测下桩一个固定登录 ID
        stp.when(StpUtil::getLoginIdDefaultNull).thenReturn(loginId);
        return stp;
    }

    private static void setUserContext() {
        UserContext context = new UserContext();
        context.setId(USER_ID);
        context.setAccountType("SYS_USER");
        UserContextHolder.setContext(context, false);
    }
}

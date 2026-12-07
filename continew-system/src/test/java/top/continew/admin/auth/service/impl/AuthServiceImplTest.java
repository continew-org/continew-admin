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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.auth.LoginHandler;
import top.continew.admin.auth.LoginHandlerFactory;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.LoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.model.resp.RouteResp;
import top.continew.admin.auth.service.AuthService;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.enums.MenuTypeEnum;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.service.ClientService;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.extension.crud.autoconfigure.CrudProperties;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 认证业务流程测试。
 *
 * <p>覆盖客户端校验（不存在/禁用/未授权认证类型）、处理器缺失报错与登录前置、
 * 登录、后置的调用顺序。处理器与客户端服务用 Mockito 模拟，不依赖 Spring 上下文。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AuthServiceImplTest {

    private ClientService clientService;
    private LoginHandler<LoginReq> loginHandler;
    private LoginHandlerFactory loginHandlerFactory;
    private AuthServiceImpl authService;
    private MockedStatic<SpringUtil> springUtilMock;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        // ValidationUtils 静态块经 SpringUtil 取 jakarta Validator，纯单测下桩一个恒通过的校验器
        springUtilMock = mockStatic(SpringUtil.class);
        jakarta.validation.Validator jakartaValidator = mock(jakarta.validation.Validator.class);
        when(jakartaValidator.validate(any())).thenReturn(java.util.Set.of());
        springUtilMock.when(() -> SpringUtil
            .getBean(jakarta.validation.Validator.class)).thenReturn(jakartaValidator);
        clientService = mock(ClientService.class);
        loginHandler = mock(LoginHandler.class);
        doReturn(AuthTypeEnum.ACCOUNT).when(loginHandler).getAuthType();
        loginHandlerFactory = new LoginHandlerFactory(java.util.List.of(loginHandler));
        authService =
            new AuthServiceImpl(loginHandlerFactory, clientService, mock(RoleService.class),
                mock(MenuService.class), mock(CrudProperties.class));
    }

    @AfterEach
    void tearDown() {
        springUtilMock.close();
    }

    private static ClientResp client(DisEnableStatusEnum status) {
        ClientResp client = new ClientResp();
        client.setAuthType(java.util.List.of(AuthTypeEnum.ACCOUNT.getValue()));
        client.setStatus(status);
        return client;
    }

    private static LoginReq loginReq() {
        LoginReq req = new LoginReq();
        req.setAuthType(AuthTypeEnum.ACCOUNT);
        return req;
    }

    @Test
    void localeOverloadCanCallAnExistingSingleArgumentImplementation() {
        AuthService legacy = mock(AuthService.class);
        List<RouteResp> routes = List.of(new RouteResp());
        when(legacy.buildRouteTree(8L)).thenReturn(routes);
        when(legacy.buildRouteTree(8L, Locale.US)).thenCallRealMethod();
        assertEquals(routes, legacy.buildRouteTree(8L, Locale.US));
        verify(legacy).buildRouteTree(8L);
    }

    @Test
    void routeProjectionNeverChangesTheCachedRoleMenus() {
        MenuResp menu = new MenuResp();
        menu.setId(20L);
        menu.setParentId(0L);
        menu.setType(MenuTypeEnum.MENU);
        menu.setSort(1);
        menu.setTitle("自定义标题");
        menu.setTitleEn("enum.auth_type_enum.EMAIL");
        menu.setPath("/custom");
        menu.setPermission("test:menu:list");
        MenuResp button = new MenuResp();
        button.setType(MenuTypeEnum.BUTTON);
        MenuService menus = mock(MenuService.class);
        RoleService roles = mock(RoleService.class);
        when(roles.listByUserId(8L))
            .thenReturn(Set.of(new RoleContext(9L, "test", DataScopeEnum.SELF)));
        when(menus.listByRoleId(9L)).thenReturn(List.of(menu, button));
        AuthServiceImpl service =
            new AuthServiceImpl(loginHandlerFactory, clientService, roles, menus,
                new CrudProperties());
        for (Locale locale : List.of(Locale.US, Locale.SIMPLIFIED_CHINESE, Locale.US)) {
            List<RouteResp> routes = service.buildRouteTree(8L, locale);
            assertEquals(1, routes.size());
            RouteResp route = routes.get(0);
            assertEquals(Locale.US.equals(locale) ? "enum.auth_type_enum.EMAIL" : "自定义标题",
                route.getTitle());
            assertEquals(20L, route.getId());
            assertEquals("/custom", route.getPath());
            assertEquals("test:menu:list", route.getPermission());
            assertEquals("自定义标题", menu.getTitle());
        }
        assertEquals("自定义标题", service.buildRouteTree(8L).get(0).getTitle());
        menu.setTitleEn(null);
        assertEquals("自定义标题", service.buildRouteTree(8L, Locale.US).get(0).getTitle());
    }

    @Test
    void shouldThrowWhenClientNotExists() {
        when(clientService.getByClientId("not-exist")).thenReturn(null);
        LoginReq req = loginReq();
        req.setClientId("not-exist");

        BadRequestException exception = assertThrows(BadRequestException.class, () -> authService
            .login(req, mock(HttpServletRequest.class), mock(HttpServletResponse.class)));

        assertEquals("客户端不存在", exception.getMessage());
        verify(loginHandler, never()).login(any(), any(), any(), any());
    }

    @Test
    void shouldThrowWhenClientDisabled() {
        when(clientService.getByClientId("client-1"))
            .thenReturn(client(DisEnableStatusEnum.DISABLE));
        LoginReq req = loginReq();
        req.setClientId("client-1");

        BadRequestException exception = assertThrows(BadRequestException.class, () -> authService
            .login(req, mock(HttpServletRequest.class), mock(HttpServletResponse.class)));

        assertEquals("客户端已禁用", exception.getMessage());
    }

    @Test
    void shouldThrowWhenAuthTypeNotAuthorized() {
        when(clientService.getByClientId("client-1"))
            .thenReturn(client(DisEnableStatusEnum.ENABLE));
        LoginReq req = loginReq();
        req.setAuthType(AuthTypeEnum.EMAIL);
        req.setClientId("client-1");

        BadRequestException exception = assertThrows(BadRequestException.class, () -> authService
            .login(req, mock(HttpServletRequest.class), mock(HttpServletResponse.class)));

        assertEquals("该客户端暂未授权 [邮箱] 认证", exception.getMessage());
    }

    @Test
    void shouldThrowWhenHandlerMissing() {
        // 客户端授权了 PHONE，但工厂只注册了 ACCOUNT 处理器
        ClientResp authorizedClient = client(DisEnableStatusEnum.ENABLE);
        authorizedClient
            .setAuthType(java.util.List.of(AuthTypeEnum.ACCOUNT.getValue(), AuthTypeEnum.PHONE
                .getValue()));
        when(clientService.getByClientId("client-1")).thenReturn(authorizedClient);
        LoginReq req = loginReq();
        req.setAuthType(AuthTypeEnum.PHONE);
        req.setClientId("client-1");

        BadRequestException exception = assertThrows(BadRequestException.class, () -> authService
            .login(req, mock(HttpServletRequest.class), mock(HttpServletResponse.class)));

        assertEquals("不支持的认证类型 [手机号]", exception.getMessage());
    }

    @Test
    void shouldNotFallBackToSysUserHandlerForClientOfAnotherAccountType() {
        // 只注册了系统用户的 ACCOUNT 处理器，会员客户端不能借用它认证
        ClientResp memberClient = client(DisEnableStatusEnum.ENABLE);
        memberClient.setAccountType("MEMBER");
        when(clientService.getByClientId("member-app")).thenReturn(memberClient);
        LoginReq req = loginReq();
        req.setClientId("member-app");

        BadRequestException exception = assertThrows(BadRequestException.class, () -> authService
            .login(req, mock(HttpServletRequest.class), mock(HttpServletResponse.class)));

        assertEquals("不支持的认证类型 [账号]", exception.getMessage());
        verify(loginHandler, never()).login(any(), any(), any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldRouteToTheHandlerOfTheClientAccountType() {
        LoginHandler<LoginReq> memberHandler = mock(LoginHandler.class);
        doReturn(AuthTypeEnum.ACCOUNT).when(memberHandler).getAuthType();
        doReturn("MEMBER").when(memberHandler).getAccountType();
        AuthServiceImpl service = new AuthServiceImpl(new LoginHandlerFactory(java.util.List.of(
            loginHandler, memberHandler)), clientService, mock(RoleService.class),
            mock(MenuService.class), mock(CrudProperties.class));
        ClientResp memberClient = client(DisEnableStatusEnum.ENABLE);
        memberClient.setAccountType("MEMBER");
        when(clientService.getByClientId("member-app")).thenReturn(memberClient);
        LoginReq req = loginReq();
        req.setClientId("member-app");
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        LoginResp expected = LoginResp.builder().accessToken("member-token").build();
        doReturn(expected).when(memberHandler).login(same(req), same(memberClient),
            same(request), same(response));

        assertEquals(expected, service.login(req, request, response));
        verify(loginHandler, never()).login(any(), any(), any(), any());
    }

    @Test
    void shouldRunPreLoginLoginPostLoginInOrder() {
        when(clientService.getByClientId("client-1"))
            .thenReturn(client(DisEnableStatusEnum.ENABLE));
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        LoginResp expected = LoginResp.builder()
            .accessToken("token")
            .build();
        LoginReq req = loginReq();
        req.setClientId("client-1");
        ClientResp client = clientService.getByClientId("client-1");
        doReturn(expected).when(loginHandler).login(same(req), same(client), same(request),
            same(response));

        LoginResp resp = authService.login(req, request, response);

        assertEquals(expected, resp);
        org.mockito.InOrder order = inOrder(loginHandler);
        order.verify(loginHandler).preLogin(same(req), org.mockito.ArgumentMatchers.any(),
            same(request));
        order.verify(loginHandler).login(same(req), org.mockito.ArgumentMatchers.any(),
            same(request), same(response));
        order.verify(loginHandler).postLogin(same(req), org.mockito.ArgumentMatchers.any(),
            same(request));
    }
}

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
import static org.junit.jupiter.api.Assertions.assertNull;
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
import top.continew.admin.system.model.entity.MenuDO;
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

    private static MenuResp routeMenu(long id, long parentId, MenuTypeEnum type, int sort,
        String title, String titleEn, String path) {
        MenuResp menu = new MenuResp();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setType(type);
        menu.setSort(sort);
        menu.setTitle(title);
        menu.setTitleEn(titleEn);
        menu.setPath(path);
        menu.setName("menu" + id);
        menu.setComponent("/component/" + id);
        menu.setRedirect("/redirect/" + id);
        menu.setPermission("perm:" + id);
        menu.setIsExternal(false);
        menu.setIsCache(false);
        menu.setIsHidden(false);
        return menu;
    }

    private static MenuDO ancestorMenu(long id, long parentId, MenuTypeEnum type, int sort,
        String title, String titleEn) {
        MenuDO menu = new MenuDO();
        menu.setId(id);
        menu.setParentId(parentId);
        menu.setType(type);
        menu.setSort(sort);
        menu.setTitle(title);
        menu.setTitleEn(titleEn);
        menu.setPath("/ancestor/" + id);
        menu.setName("ancestor" + id);
        menu.setComponent("/ancestor/component/" + id);
        menu.setRedirect("/ancestor/redirect/" + id);
        menu.setPermission("ancestor:perm:" + id);
        menu.setIsExternal(true);
        menu.setIsCache(true);
        menu.setIsHidden(true);
        menu.setStatus(DisEnableStatusEnum.ENABLE);
        return menu;
    }

    private AuthServiceImpl routeService(MenuService menus) {
        RoleService roles = mock(RoleService.class);
        when(roles.listByUserId(8L))
            .thenReturn(Set.of(new RoleContext(9L, "test", DataScopeEnum.SELF)));
        when(menus.listCurrentTenantMenuIds()).thenReturn(null);
        return new AuthServiceImpl(loginHandlerFactory, clientService, roles, menus,
            new CrudProperties());
    }

    private static MenuService routeMenusWithLeafAndAncestors(MenuResp leaf, MenuDO... ancestors) {
        MenuService menus = mock(MenuService.class);
        when(menus.listByRoleId(9L)).thenReturn(List.of(leaf));
        when(menus.listAncestors(any())).thenReturn(List.of(ancestors));
        return menus;
    }

    private static RouteResp singleRoute(AuthServiceImpl service, Locale locale) {
        List<RouteResp> routes = service.buildRouteTree(8L, locale);
        assertEquals(1, routes.size());
        return routes.get(0);
    }

    @Test
    void synthesizesNavigationOnlyAncestorsForGrantedLeaf() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 3, "用户管理", "User Management",
            "/system/user");
        leaf.setIsHidden(true);
        MenuDO parent = ancestorMenu(1010L, 1000L, MenuTypeEnum.DIR, 2, "系统管理", "System");
        MenuDO root = ancestorMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "平台", "Platform");
        root.setIsHidden(false);
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, parent, root);
        AuthServiceImpl service = this.routeService(menus);

        RouteResp rootRoute = singleRoute(service, Locale.US);

        assertEquals(1000L, rootRoute.getId());
        assertEquals("Platform", rootRoute.getTitle());
        assertEquals(Boolean.TRUE, rootRoute.getNavigationOnly());
        assertNull(rootRoute.getPath());
        assertNull(rootRoute.getName());
        assertNull(rootRoute.getComponent());
        assertNull(rootRoute.getRedirect());
        assertNull(rootRoute.getPermission());
        assertEquals(Boolean.FALSE, rootRoute.getIsExternal());
        assertEquals(Boolean.FALSE, rootRoute.getIsCache());
        assertEquals(Boolean.FALSE, rootRoute.getIsHidden());
        assertEquals(1, rootRoute.getChildren().size());
        RouteResp parentRoute = rootRoute.getChildren().get(0);
        assertEquals(1010L, parentRoute.getId());
        assertEquals("System", parentRoute.getTitle());
        assertEquals(Boolean.TRUE, parentRoute.getNavigationOnly());
        assertEquals(Boolean.TRUE, parentRoute.getIsHidden());
        assertEquals(1, parentRoute.getChildren().size());
    }

    @Test
    void preservesLeafRouteMetadataUnderNavigationOnlyAncestors() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 3, "用户管理", "User Management",
            "/system/user");
        leaf.setName("User");
        leaf.setComponent("/system/user/index");
        leaf.setRedirect("/system/user/redirect");
        leaf.setPermission("system:user:list");
        leaf.setIsHidden(true);
        MenuDO parent = ancestorMenu(1010L, 1000L, MenuTypeEnum.DIR, 2, "系统管理", "System");
        MenuDO root = ancestorMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "平台", "Platform");
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, parent, root);
        AuthServiceImpl service = this.routeService(menus);

        RouteResp rootRoute = singleRoute(service, Locale.US);
        RouteResp leafRoute = rootRoute.getChildren().get(0).getChildren().get(0);

        assertEquals(1030L, leafRoute.getId());
        assertEquals("User Management", leafRoute.getTitle());
        assertNull(leafRoute.getNavigationOnly());
        assertEquals("/system/user", leafRoute.getPath());
        assertEquals("User", leafRoute.getName());
        assertEquals("/system/user/index", leafRoute.getComponent());
        assertEquals("/system/user/redirect", leafRoute.getRedirect());
        assertEquals("system:user:list", leafRoute.getPermission());
        assertEquals(Boolean.TRUE, leafRoute.getIsHidden());
    }

    @Test
    void localizesSynthesizedAncestorsWithoutMutatingCachedSources() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 3, "用户管理", "User Management",
            "/system/user");
        leaf.setPermission("system:user:list");
        MenuDO parent = ancestorMenu(1010L, 1000L, MenuTypeEnum.DIR, 2, "系统管理", "System");
        MenuDO root = ancestorMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "平台", "Platform");
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, parent, root);
        AuthServiceImpl service = this.routeService(menus);

        RouteResp rootRoute = singleRoute(service, Locale.SIMPLIFIED_CHINESE);

        assertEquals("平台", rootRoute.getTitle());
        assertEquals("系统管理", rootRoute.getChildren().get(0).getTitle());
        assertEquals("系统管理", parent.getTitle());
        assertEquals("/ancestor/1010", parent.getPath());
        assertEquals("ancestor:perm:1010", parent.getPermission());
        assertEquals("/system/user", leaf.getPath());
        assertEquals("system:user:list", leaf.getPermission());
        assertEquals("用户管理", leaf.getTitle());
    }

    @Test
    void keepsGrantedAncestorsAsRealRoutesWithoutSynthesizing() {
        MenuResp parent = routeMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "系统管理", "System", "/system");
        parent.setName("System");
        parent.setComponent("Layout");
        parent.setRedirect("/system/user");
        parent.setPermission("system:list");
        MenuResp leaf = routeMenu(1010L, 1000L, MenuTypeEnum.MENU, 2, "用户管理", "User",
            "/system/user");
        leaf.setPermission("system:user:list");
        MenuService menus = mock(MenuService.class);
        when(menus.listByRoleId(9L)).thenReturn(List.of(leaf, parent));

        List<RouteResp> routes = this.routeService(menus).buildRouteTree(8L);

        assertEquals(1, routes.size());
        RouteResp parentRoute = routes.get(0);
        assertEquals(1000L, parentRoute.getId());
        assertNull(parentRoute.getNavigationOnly());
        assertEquals("/system", parentRoute.getPath());
        assertEquals("System", parentRoute.getName());
        assertEquals("Layout", parentRoute.getComponent());
        assertEquals("/system/user", parentRoute.getRedirect());
        assertEquals("system:list", parentRoute.getPermission());
        assertEquals(1, parentRoute.getChildren().size());
        RouteResp leafRoute = parentRoute.getChildren().get(0);
        assertNull(leafRoute.getNavigationOnly());
        assertEquals("/system/user", leafRoute.getPath());
        assertEquals("system:user:list", leafRoute.getPermission());
        verify(menus, never()).listAncestors(any());
    }

    @Test
    void ignoresButtonsAndDoesNotSynthesizeButtonAncestors() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 1, "页面", null, "/page");
        MenuResp button = routeMenu(1040L, 1030L, MenuTypeEnum.BUTTON, 2, "按钮", null, null);
        MenuResp orphanButton = routeMenu(1050L, 999L, MenuTypeEnum.BUTTON, 3, "独立按钮", null, null);
        MenuDO parent = ancestorMenu(1010L, 0L, MenuTypeEnum.DIR, 1, "父级", null);
        MenuDO buttonAncestor = ancestorMenu(1020L, 0L, MenuTypeEnum.BUTTON, 0, "按钮父级", null);
        MenuService menus = mock(MenuService.class);
        when(menus.listByRoleId(9L)).thenReturn(List.of(leaf, button, orphanButton));
        when(menus.listAncestors(any())).thenReturn(List.of(parent, buttonAncestor));

        List<RouteResp> routes = this.routeService(menus).buildRouteTree(8L);

        assertEquals(1, routes.size());
        RouteResp parentRoute = routes.get(0);
        assertEquals(1010L, parentRoute.getId());
        assertEquals(Boolean.TRUE, parentRoute.getNavigationOnly());
        assertEquals(1, parentRoute.getChildren().size());
        RouteResp leafRoute = parentRoute.getChildren().get(0);
        assertEquals(1030L, leafRoute.getId());
        assertNull(leafRoute.getChildren());
        verify(menus).listAncestors(Set.of(1010L));
    }

    @Test
    void dropsRouteWhenMissingParentIsButton() {
        MenuResp leaf = routeMenu(1030L, 1020L, MenuTypeEnum.MENU, 1, "页面", null, "/page");
        MenuDO buttonAncestor = ancestorMenu(1020L, 0L, MenuTypeEnum.BUTTON, 0, "按钮父级", null);
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, buttonAncestor);

        assertEquals(0, this.routeService(menus).buildRouteTree(8L).size());
    }

    @Test
    void dropsRoutesWhenAncestorUnavailableOrDisabled() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 1, "页面", null, "/page");
        MenuService unavailableMenus = routeMenusWithLeafAndAncestors(leaf);
        assertEquals(0, this.routeService(unavailableMenus).buildRouteTree(8L).size());

        MenuDO disabled = ancestorMenu(1010L, 0L, MenuTypeEnum.DIR, 1, "禁用父级", null);
        disabled.setStatus(DisEnableStatusEnum.DISABLE);
        MenuService disabledMenus = routeMenusWithLeafAndAncestors(leaf, disabled);
        assertEquals(0, this.routeService(disabledMenus).buildRouteTree(8L).size());
        verify(disabledMenus).listAncestors(Set.of(1010L));
    }

    @Test
    void ordersSiblingsAndSynthesizedAncestorsStably() {
        MenuResp first = routeMenu(1031L, 1010L, MenuTypeEnum.MENU, 2, "第二", null, "/second");
        MenuResp smallest = routeMenu(1032L, 1010L, MenuTypeEnum.MENU, 1, "最前", null, "/first");
        MenuResp sameSort = routeMenu(1033L, 1010L, MenuTypeEnum.MENU, 2, "第三", null, "/third");
        MenuDO parent = ancestorMenu(1010L, 0L, MenuTypeEnum.DIR, 1, "父级", null);
        MenuService menus = mock(MenuService.class);
        when(menus.listByRoleId(9L)).thenReturn(List.of(sameSort, first, smallest));
        when(menus.listAncestors(any())).thenReturn(List.of(parent));

        List<RouteResp> routes = this.routeService(menus).buildRouteTree(8L);

        assertEquals(1, routes.size());
        RouteResp parentRoute = routes.get(0);
        assertEquals(1010L, parentRoute.getId());
        assertEquals(Boolean.TRUE, parentRoute.getNavigationOnly());
        assertEquals(List.of(1032L, 1031L, 1033L),
            parentRoute.getChildren().stream().map(RouteResp::getId).toList());
    }

    @Test
    void synthesizesOnlyTenantAllowedAncestorsAndPromotesChildren() {
        MenuResp leaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 3, "用户管理", null,
            "/system/user");
        MenuDO parent = ancestorMenu(1010L, 1000L, MenuTypeEnum.DIR, 2, "系统管理", null);
        MenuDO root = ancestorMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "平台", null);
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, parent, root);
        AuthServiceImpl service = this.routeService(menus);
        when(menus.listCurrentTenantMenuIds()).thenReturn(List.of(1010L));

        RouteResp parentRoute = singleRoute(service, Locale.SIMPLIFIED_CHINESE);

        assertEquals(1010L, parentRoute.getId());
        assertEquals(Boolean.TRUE, parentRoute.getNavigationOnly());
        assertEquals(0L, parentRoute.getParentId());
        assertEquals(1, parentRoute.getChildren().size());
        assertEquals(1030L, parentRoute.getChildren().get(0).getId());
        verify(menus).listAncestors(Set.of(1010L));
    }

    @Test
    void promotesGrantedMenuAboveTenantExcludedAncestorWithoutMutatingSource() {
        MenuResp leaf = routeMenu(1030L, 1000L, MenuTypeEnum.MENU, 3, "用户管理", null,
            "/system/user");
        MenuDO root = ancestorMenu(1000L, 0L, MenuTypeEnum.DIR, 1, "平台", null);
        MenuService menus = routeMenusWithLeafAndAncestors(leaf, root);
        AuthServiceImpl service = this.routeService(menus);
        when(menus.listCurrentTenantMenuIds()).thenReturn(List.of(1010L));

        RouteResp leafRoute = singleRoute(service, Locale.SIMPLIFIED_CHINESE);

        assertEquals(1030L, leafRoute.getId());
        assertEquals(0L, leafRoute.getParentId());
        assertNull(leafRoute.getNavigationOnly());
        assertEquals("/system/user", leafRoute.getPath());
        assertEquals(1000L, leaf.getParentId());
        assertEquals("/system/user", leaf.getPath());
        verify(menus).listAncestors(Set.of(1000L));
    }

    @Test
    void batchesAncestorLookupAcrossAllMissingParents() {
        MenuResp firstLeaf = routeMenu(1030L, 1010L, MenuTypeEnum.MENU, 1, "页面一", null,
            "/page-one");
        MenuResp secondLeaf = routeMenu(1040L, 1020L, MenuTypeEnum.MENU, 2, "页面二", null,
            "/page-two");
        MenuDO firstParent = ancestorMenu(1010L, 0L, MenuTypeEnum.DIR, 1, "父级一", null);
        MenuDO secondParent = ancestorMenu(1020L, 0L, MenuTypeEnum.DIR, 2, "父级二", null);
        MenuService menus = mock(MenuService.class);
        when(menus.listByRoleId(9L)).thenReturn(List.of(firstLeaf, secondLeaf));
        when(menus.listAncestors(any())).thenReturn(List.of(firstParent, secondParent));

        List<RouteResp> routes = this.routeService(menus).buildRouteTree(8L);

        assertEquals(2, routes.size());
        assertEquals(List.of(1010L, 1020L),
            routes.stream().map(RouteResp::getId).toList());
        verify(menus).listAncestors(Set.of(1010L, 1020L));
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
        verify(menus, never()).listAncestors(any());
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

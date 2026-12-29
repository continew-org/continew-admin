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

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.tree.Tree;
import cn.hutool.core.lang.tree.TreeNodeConfig;
import cn.hutool.core.lang.tree.TreeUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.auth.LoginHandler;
import top.continew.admin.auth.LoginHandlerFactory;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.LoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.model.resp.RouteResp;
import top.continew.admin.auth.service.AuthService;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.i18n.SupportedLocales;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.enums.MenuTypeEnum;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.service.ClientService;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.extension.crud.annotation.TreeField;
import top.continew.starter.extension.crud.autoconfigure.CrudProperties;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 认证业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {

    private final LoginHandlerFactory loginHandlerFactory;
    private final ClientService clientService;
    private final RoleService roleService;
    private final MenuService menuService;
    private final CrudProperties crudProperties;

    @Override
    public LoginResp login(LoginReq req, HttpServletRequest request,
        HttpServletResponse response) {
        AuthTypeEnum authType = req.getAuthType();
        // 校验客户端
        ClientResp client = clientService.getByClientId(req.getClientId());
        if (client == null) {
            throw AdminMessages.badRequest("auth.client.notFound");
        }
        AdminMessages.reject(DisEnableStatusEnum.DISABLE.equals(client.getStatus()),
            "auth.client.disabled");
        if (!client.getAuthType().contains(authType.getValue())) {
            throw AdminMessages.badRequest("auth.client.typeNotAuthorized",
                AdminMessages.enumLabel("auth_type_enum", authType, authType.getDescription()));
        }
        // 获取处理器
        LoginHandler<LoginReq> loginHandler = loginHandlerFactory.getHandler(authType);
        if (loginHandler == null) {
            throw AdminMessages.badRequest("auth.client.unsupportedType",
                AdminMessages.enumLabel("auth_type_enum", authType, authType.getDescription()));
        }
        // 登录前置处理
        loginHandler.preLogin(req, client, request);
        // 登录
        LoginResp resp = loginHandler.login(req, client, request, response);
        // 登录后置处理
        loginHandler.postLogin(req, client, request);
        return resp;
    }

    @Override
    public List<RouteResp> buildRouteTree(Long userId) {
        return buildRouteTree(userId, Locale.SIMPLIFIED_CHINESE);
    }

    @Override
    public List<RouteResp> buildRouteTree(Long userId, Locale locale) {
        Set<RoleContext> roles = roleService.listByUserId(userId);
        if (CollUtil.isEmpty(roles)) {
            return new ArrayList<>(0);
        }
        List<MenuResp> routeMenus = this.listRouteMenus(roles);
        if (CollUtil.isEmpty(routeMenus)) {
            return new ArrayList<>(0);
        }
        Set<Long> navigationOnlyIds = new LinkedHashSet<>();
        List<MenuResp> allRouteMenus = this.completeRouteMenus(routeMenus, navigationOnlyIds);
        allRouteMenus.sort(Comparator
            .comparing(MenuResp::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(MenuResp::getId, Comparator.nullsLast(Long::compareTo)));
        TreeField treeField = MenuResp.class.getDeclaredAnnotation(TreeField.class);
        TreeNodeConfig treeNodeConfig =
            crudProperties.getTreeDictModel().genTreeNodeConfig(treeField);
        List<Tree<Long>> routeTrees =
            TreeUtil.build(allRouteMenus, treeField.rootId(), treeNodeConfig,
                (menu, tree) -> fillRouteTree(menu, tree, navigationOnlyIds, locale));
        if (CollUtil.isEmpty(routeTrees)) {
            return new ArrayList<>(0);
        }
        return BeanUtil.copyToList(routeTrees, RouteResp.class);
    }

    /**
     * 汇总当前用户可访问的路由菜单，超级管理员加载全部菜单。
     *
     * @param roles 角色上下文集合
     * @return 路由菜单列表
     */
    private List<MenuResp> listRouteMenus(Set<RoleContext> roles) {
        Set<MenuResp> menus = new LinkedHashSet<>();
        if (roles.stream()
            .anyMatch(role -> SystemConstants.SUPER_ADMIN_ROLE_ID.equals(role.getId()))) {
            menus.addAll(menuService.listByRoleId(SystemConstants.SUPER_ADMIN_ROLE_ID));
        } else {
            roles.forEach(role -> menus.addAll(menuService.listByRoleId(role.getId())));
        }
        return menus.stream().filter(menu -> !MenuTypeEnum.BUTTON.equals(menu.getType()))
            .toList();
    }

    /**
     * 补齐路由菜单缺失的导航祖先，并提升不可用父级下的子菜单。
     *
     * @param routeMenus 路由菜单列表
     * @param navigationOnlyIds 仅用于导航的菜单 ID 集合
     * @return 补全后的路由菜单列表
     */
    private List<MenuResp> completeRouteMenus(List<MenuResp> routeMenus,
        Set<Long> navigationOnlyIds) {
        Map<Long, MenuResp> menuMap = new LinkedHashMap<>();
        routeMenus.forEach(menu -> menuMap.putIfAbsent(menu.getId(), menu));
        Set<Long> missingParentIds = new LinkedHashSet<>();
        routeMenus.forEach(menu -> collectMissingParentId(menu.getParentId(), menuMap,
            missingParentIds));
        if (missingParentIds.isEmpty()) {
            return new ArrayList<>(menuMap.values());
        }
        List<Long> tenantMenuIds = menuService.listCurrentTenantMenuIds();
        Set<Long> tenantScope =
            tenantMenuIds == null ? null : new HashSet<>(tenantMenuIds);
        Set<Long> excludedParentIds = new LinkedHashSet<>();
        for (MenuDO ancestor : menuService.listAncestors(missingParentIds)) {
            if (isUsableAncestor(ancestor, menuMap)) {
                if (tenantScope == null || tenantScope.contains(ancestor.getId())) {
                    addNavigationOnlyAncestor(ancestor, menuMap, navigationOnlyIds);
                } else {
                    excludedParentIds.add(ancestor.getId());
                }
            }
        }
        if (!excludedParentIds.isEmpty()) {
            promoteOutOfScopeChildren(menuMap, excludedParentIds);
        }
        return new ArrayList<>(menuMap.values());
    }

    /**
     * 判断缺失祖先是否可作为仅导航菜单补齐。
     *
     * @param ancestor 祖先菜单
     * @param menuMap 按菜单 ID 映射的菜单信息
     * @return 是否可补齐
     */
    private static boolean isUsableAncestor(MenuDO ancestor,
        Map<Long, MenuResp> menuMap) {
        return ancestor != null && ancestor.getId() != null
            && !menuMap.containsKey(ancestor.getId()) && ancestor.getType() != null
            && !MenuTypeEnum.BUTTON.equals(ancestor.getType())
            && DisEnableStatusEnum.ENABLE.equals(ancestor.getStatus());
    }

    /**
     * 将缺失祖先复制为仅导航菜单并登记到集合。
     *
     * @param ancestor 祖先菜单
     * @param menuMap 按菜单 ID 映射的菜单信息
     * @param navigationOnlyIds 仅用于导航的菜单 ID 集合
     */
    private static void addNavigationOnlyAncestor(MenuDO ancestor,
        Map<Long, MenuResp> menuMap,
        Set<Long> navigationOnlyIds) {
        MenuResp navigationOnly = toNavigationOnlyMenu(ancestor);
        menuMap.put(navigationOnly.getId(), navigationOnly);
        navigationOnlyIds.add(navigationOnly.getId());
    }

    /**
     * 将父级被排除的菜单提升到根级，避免路由树断裂。
     *
     * @param menuMap 按菜单 ID 映射的菜单信息
     * @param excludedParentIds 需要提升子节点的父级 ID 集合
     */
    private static void promoteOutOfScopeChildren(Map<Long, MenuResp> menuMap,
        Set<Long> excludedParentIds) {
        for (MenuResp menu : new ArrayList<>(menuMap.values())) {
            if (excludedParentIds.contains(menu.getParentId())) {
                MenuResp promoted = BeanUtil.copyProperties(menu, MenuResp.class);
                promoted.setParentId(GlobalConstants.ROOT_PARENT_ID);
                menuMap.put(promoted.getId(), promoted);
            }
        }
    }

    /**
     * 记录尚未加载且非根级的父级菜单 ID。
     *
     * @param parentId 父级 ID
     * @param menuMap 按菜单 ID 映射的菜单信息
     * @param pendingParentIds 待补齐的父级菜单 ID 集合
     */
    private static void collectMissingParentId(Long parentId,
        Map<Long, MenuResp> menuMap,
        Set<Long> pendingParentIds) {
        if (parentId == null || GlobalConstants.ROOT_PARENT_ID.equals(parentId)
            || menuMap.containsKey(parentId)) {
            return;
        }
        pendingParentIds.add(parentId);
    }

    /**
     * 将祖先菜单转换为仅用于导航的菜单响应。
     *
     * @param ancestor 祖先菜单
     * @return 仅导航菜单响应
     */
    private static MenuResp toNavigationOnlyMenu(MenuDO ancestor) {
        MenuResp menu = new MenuResp();
        menu.setId(ancestor.getId());
        menu.setParentId(ancestor.getParentId());
        menu.setTitle(ancestor.getTitle());
        menu.setTitleEn(ancestor.getTitleEn());
        menu.setType(ancestor.getType());
        menu.setSort(ancestor.getSort());
        menu.setIcon(ancestor.getIcon());
        menu.setIsExternal(false);
        menu.setIsCache(false);
        menu.setIsHidden(Boolean.TRUE.equals(ancestor.getIsHidden()));
        return menu;
    }

    /**
     * 将菜单信息填充到路由树节点并标记是否仅导航。
     *
     * @param menu 菜单信息
     * @param tree 权限树
     * @param navigationOnlyIds 仅用于导航的菜单 ID 集合
     * @param locale 语言环境
     */
    private static void fillRouteTree(MenuResp menu,
        Tree<Long> tree,
        Set<Long> navigationOnlyIds,
        Locale locale) {
        boolean navigationOnly = navigationOnlyIds.contains(menu.getId());
        tree.setId(menu.getId());
        tree.setParentId(menu.getParentId());
        tree.setName(
            SupportedLocales.displayLabel(menu.getTitle(), menu.getTitleEn(), locale));
        tree.setWeight(menu.getSort());
        tree.putExtra("type", menu.getType().getValue());
        tree.putExtra("path", navigationOnly ? null : menu.getPath());
        tree.putExtra("name", navigationOnly ? null : menu.getName());
        tree.putExtra("component", navigationOnly ? null : menu.getComponent());
        tree.putExtra("redirect", navigationOnly ? null : menu.getRedirect());
        tree.putExtra("icon", menu.getIcon());
        tree.putExtra("isExternal",
            navigationOnly ? Boolean.FALSE : menu.getIsExternal());
        tree.putExtra("isCache", navigationOnly ? Boolean.FALSE : menu.getIsCache());
        tree.putExtra("isHidden", menu.getIsHidden());
        tree.putExtra("permission", navigationOnly ? null : menu.getPermission());
        if (navigationOnly) {
            tree.putExtra("navigationOnly", Boolean.TRUE);
        }
    }
}

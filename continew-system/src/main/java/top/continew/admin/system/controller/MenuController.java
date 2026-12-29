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

package top.continew.admin.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.base.controller.BaseController;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.security.PlatformIdentityGuard;
import top.continew.admin.system.model.query.MenuQuery;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.service.MenuService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.core.util.UrlUtils;
import top.continew.starter.extension.crud.annotation.CrudApi;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

import java.lang.reflect.Method;

/**
 * 菜单管理 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "菜单管理 API")
@RestController
@RequiredArgsConstructor
@CrudRequestMapping(value = "/system/menu",
    api = {Api.TREE, Api.GET, Api.CREATE, Api.UPDATE, Api.BATCH_DELETE,
        Api.TREE_DICT})
public class MenuController
    extends BaseController<MenuService, MenuResp, MenuResp, MenuQuery, MenuReq> {

    /**
     * 清理全部角色菜单缓存。
     */
    @Operation(summary = "清除缓存", description = "清除缓存")
    @SaCheckPermission("system:menu:clearCache")
    @DeleteMapping("/cache")
    public void clearCache() {
        PlatformIdentityGuard.requirePlatformAccount();
        CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX);
    }

    @Override
    public void preHandle(CrudApi crudApi, Object[] args, Method targetMethod, Class<?> targetClass)
        throws Exception {
        PlatformIdentityGuard.requirePlatformAccount();
        super.preHandle(crudApi, args, targetMethod, targetClass);
        Api api = crudApi.value();
        if (!(Api.CREATE.equals(api) || Api.UPDATE.equals(api))) {
            return;
        }
        MenuReq req = (MenuReq) args[0];
        Boolean isExternal = ObjectUtil.defaultIfNull(req.getIsExternal(), false);
        String path = req.getPath();
        AdminMessages.reject(Boolean.TRUE.equals(isExternal) && !UrlUtils
            .isHttpUrl(path), "system.menu.externalRouteInvalid");
        // 非外链菜单参数修正
        if (Boolean.FALSE.equals(isExternal)) {
            AdminMessages.reject(UrlUtils.isHttpUrl(path), "system.menu.routeInvalid");
            req.setPath(StrUtil.isBlank(path) ? path
                : StrUtil.prependIfMissing(path, StringConstants.SLASH));
            req.setName(StrUtil.removePrefix(req.getName(), StringConstants.SLASH));
            req
                .setComponent(StrUtil.removePrefix(req.getComponent(), StringConstants.SLASH));
        }
    }
}

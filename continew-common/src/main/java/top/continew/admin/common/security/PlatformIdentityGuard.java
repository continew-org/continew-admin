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

package top.continew.admin.common.security;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;

/**
 * 平台身份守卫
 *
 * <p>租户、套餐等平台级接口必须在权限码之外再校验可信的平台身份：仅登录时由服务端写入会话的
 * 超级管理员角色与默认租户 ID 参与判定，不信任请求头中的租户、路径租户或同名权限码。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
public final class PlatformIdentityGuard {

    private PlatformIdentityGuard() {
    }

    /**
     * 要求当前操作者具备平台超级管理员身份
     */
    public static void requirePlatformIdentity() {
        UserContext context = currentPlatformContext();
        TenantExtensionProperties properties = SpringUtil.getBean(TenantExtensionProperties.class);
        boolean platformAdmin = context != null
            && context.isSuperAdmin()
            && properties.getDefaultTenantId() != null
            && properties.getDefaultTenantId().equals(context.getTenantId());
        AdminMessages.check(!platformAdmin, "system.platform.identityRequired");
    }

    private static UserContext currentPlatformContext() {
        return StpUtil.isLogin() ? UserContextHolder.getContext() : null;
    }
}

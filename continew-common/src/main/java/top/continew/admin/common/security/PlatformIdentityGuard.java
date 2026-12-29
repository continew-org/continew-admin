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
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * 平台身份守卫
 *
 * <p>平台级接口在权限码之外还要校验可信的平台身份，不信任请求头中的租户、路径租户或同名
 * 权限码：租户与套餐管理要求会话中的超级管理员角色与默认租户；平台共享配置与译名维护要求
 * 拦截器验签后写入请求的平台账号，即启用租户时的默认租户账号或未启用租户时的空租户账号，
 * 不要求超级管理员角色。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
public final class PlatformIdentityGuard {

    /**
     * 工具类禁止实例化。
     */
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

    /**
     * 要求当前操作者具备平台账号身份
     *
     * <p>仅认可拦截器验签后写入请求的账号身份：默认租户内的个人账号，或未启用租户时
     * 租户为空的账号；不要求超级管理员角色，也不读取请求头中的租户。</p>
     *
     * @since 5.0.0
     */
    public static void requirePlatformAccount() {
        AdminMessages.check(!isPlatformAccount(), "system.platform.accountRequired");
    }

    /**
     * 当前请求是否来自平台账号
     *
     * @return 是否平台账号
     * @since 5.0.0
     */
    public static boolean isPlatformAccount() {
        VerifiedAccount account = currentVerifiedAccount();
        return account != null && isPlatformAccount(account, SpringUtil
            .getBean(TenantExtensionProperties.class));
    }

    /**
     * 判断指定账号身份是否属于平台账号
     *
     * @param account    校验后的账号身份
     * @param properties 租户扩展配置
     * @return 是否平台账号
     * @since 5.0.0
     */
    public static boolean isPlatformAccount(VerifiedAccount account,
        TenantExtensionProperties properties) {
        if (!TenantContextHolder.isTenantEnabled()) {
            return account.tenantId() == null;
        }
        return account.tenantId() != null
            && account.tenantId().equals(properties.getDefaultTenantId());
    }

    /**
     * 获取当前请求经拦截器校验的平台身份。
     *
     * @return 已校验身份，不存在时为 null
     */
    private static VerifiedAccount currentVerifiedAccount() {
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        Object identity = request == null ? null : request.getAttribute(VerifiedAccount.ATTRIBUTE,
            RequestAttributes.SCOPE_REQUEST);
        return identity instanceof VerifiedAccount account ? account : null;
    }

    /**
     * 获取已登录会话的用户上下文，未登录时返回 null。
     *
     * @return 用户上下文，未登录时为 null
     */
    private static UserContext currentPlatformContext() {
        return StpUtil.isLogin() ? UserContextHolder.getContext() : null;
    }
}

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

package top.continew.admin.system.service.impl;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.stp.StpUtil;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.system.service.UserLocalePreferenceService;
import top.continew.admin.system.service.UserLocalePreferenceService.Account;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * 菜单和字典项共用的译名写入边界。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SharedTranslationGuard {

    static void check(String translation, String permission, TenantExtensionProperties tenants) {
        if (translation == null) {
            return;
        }
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        Object identity = request == null ? null : request.getAttribute(
            UserLocalePreferenceService.ACCOUNT_ATTRIBUTE, RequestAttributes.SCOPE_REQUEST);
        // 只使用拦截器验过的令牌身份；签名请求没有此属性，租户请求头也不能代替它。
        if (!(identity instanceof Account account) || !isPlatformAccount(account, tenants)) {
            throw new NotPermissionException(permission, StpUtil.TYPE);
        }
        StpUtil.checkPermission(permission);
    }

    private static boolean isPlatformAccount(Account account, TenantExtensionProperties tenants) {
        if (!TenantContextHolder.isTenantEnabled()) {
            return account.tenantId() == null;
        }
        return account.tenantId() != null
            && account.tenantId().equals(tenants.getDefaultTenantId());
    }
}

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
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.admin.common.security.PlatformIdentityGuard;

/**
 * 菜单和字典项共用的译名写入边界。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class SharedTranslationGuard {

    /**
     * 校验共享翻译访问权限，仅放行拦截器校验过的平台令牌身份并校验权限。
     *
     * @param translation 翻译文本
     * @param permission 权限标识
     * @param tenants 租户扩展配置
     */
    static void check(String translation, String permission, TenantExtensionProperties tenants) {
        if (translation == null) {
            return;
        }
        RequestAttributes request = RequestContextHolder.getRequestAttributes();
        Object identity = request == null ? null : request.getAttribute(VerifiedAccount.ATTRIBUTE,
            RequestAttributes.SCOPE_REQUEST);
        // 只使用拦截器验过的令牌身份；签名请求没有此属性，租户请求头也不能代替它。
        if (!(identity instanceof VerifiedAccount account) || !PlatformIdentityGuard
            .isPlatformAccount(account, tenants)) {
            throw new NotPermissionException(permission, StpUtil.TYPE);
        }
        StpUtil.checkPermission(permission);
    }
}

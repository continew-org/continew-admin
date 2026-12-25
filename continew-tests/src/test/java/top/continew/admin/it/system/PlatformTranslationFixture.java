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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import cn.dev33.satoken.stp.parameter.SaLoginParameter;
import cn.hutool.core.convert.Convert;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.Collection;
import java.util.Map;
import java.util.Set;

/**
 * 直接调用服务的译名测试使用独立登录身份，仅授予被测操作所需权限。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class PlatformTranslationFixture {

    static void run(long tenantId, String permission, Runnable work) {
        run(tenantId, Set.of(permission), work);
    }

    static void run(long tenantId, Collection<String> permissions, Runnable work) {
        SaTokenContext previousSa = SaManager.getSaTokenContext();
        RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        try {
            StpUtil.login(873641L,
                new SaLoginParameter().setExtraData(Map.of("tenantId", tenantId)));
            UserContext editor = new UserContext();
            editor.setId(StpUtil.getLoginIdAsLong());
            editor.setPermissions(Set.copyOf(permissions));
            UserContextHolder.setContext(editor, false);
            TenantUtils.execute(tenantId, () -> {
                Long tokenTenant = Convert.toLong(StpUtil.getExtra("tenantId"));
                assertThat(tokenTenant).isEqualTo(TenantContextHolder.getTenantId());
                MockHttpServletRequest request = new MockHttpServletRequest();
                request.setAttribute(VerifiedAccount.ATTRIBUTE,
                    new VerifiedAccount(editor.getId(), tokenTenant));
                RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
                work.run();
            });
        } finally {
            try {
                StpUtil.logout();
            } finally {
                UserContextHolder.clearContext();
                RequestContextHolder.setRequestAttributes(previousRequest);
                SaTokenContextMockUtil.clearContext();
                SaManager.setSaTokenContext(previousSa);
            }
        }
    }
}

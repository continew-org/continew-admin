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

package top.continew.admin.auth.support;

import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Component;
import top.continew.admin.common.api.auth.AccountProvider;
import top.continew.admin.common.api.auth.AccountTypes;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 账号体系注册表，按账号类型索引容器中的全部 {@link AccountProvider}。
 *
 * @author KAI
 * @since 5.0.0
 */
@Component
public class AccountProviderRegistry {

    /**
     * 与 {@code sys_client.account_type} 的列宽一致
     */
    private static final int MAX_ACCOUNT_TYPE_LENGTH = 32;

    private final Map<String, AccountProvider> providers = new LinkedHashMap<>();

    public AccountProviderRegistry(List<AccountProvider> providers) {
        for (AccountProvider provider : providers) {
            String accountType = provider.getAccountType();
            if (StrUtil.isBlank(accountType)) {
                throw new IllegalStateException(provider.getClass().getName() + " 的账号类型不能为空");
            }
            // 账号类型要能拼进登录标识并存进客户端表，非法值在启动时暴露，而不是等到首次登录
            AccountTypes.toAccountId(accountType, 0L);
            if (accountType.length() > MAX_ACCOUNT_TYPE_LENGTH) {
                throw new IllegalStateException("账号类型 [" + accountType + "] 长度不能超过 "
                    + MAX_ACCOUNT_TYPE_LENGTH + " 个字符");
            }
            if (this.providers.putIfAbsent(accountType, provider) != null) {
                throw new IllegalStateException("账号类型 [" + accountType
                    + "] 存在多个 AccountProvider");
            }
        }
    }

    /**
     * 获取账号体系
     *
     * @param accountType 账号类型，空白按系统用户处理
     * @return 账号体系，未注册时返回 {@code null}
     */
    public AccountProvider get(String accountType) {
        return this.providers.get(AccountTypes.normalize(accountType));
    }

    /**
     * 获取账号体系
     *
     * @param accountType 账号类型，空白按系统用户处理
     * @return 账号体系
     * @throws IllegalStateException 账号类型未注册
     */
    public AccountProvider require(String accountType) {
        AccountProvider provider = this.get(accountType);
        if (provider == null) {
            throw new IllegalStateException("账号类型 [" + AccountTypes.normalize(accountType)
                + "] 没有对应的 AccountProvider");
        }
        return provider;
    }

    /**
     * 账号类型是否已注册
     *
     * @param accountType 账号类型，空白按系统用户处理
     * @return true：已注册
     */
    public boolean contains(String accountType) {
        return this.providers.containsKey(AccountTypes.normalize(accountType));
    }

    /**
     * 列出全部账号体系
     *
     * @return 按注册顺序排列的账号体系
     */
    public List<AccountProvider> list() {
        return List.copyOf(this.providers.values());
    }
}

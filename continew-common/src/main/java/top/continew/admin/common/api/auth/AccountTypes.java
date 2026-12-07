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

package top.continew.admin.common.api.auth;

import cn.hutool.core.util.StrUtil;
import top.continew.starter.auth.refresh.token.api.AuthAccountId;

/**
 * 账号类型常量与登录标识换算。
 *
 * <p>Admin 侧默认账号体系的类型是 {@link #SYS_USER}。映射到 Starter 时它对应空账号类型，
 * 登录标识仍是纯数字的用户 ID，Redis 键与存量会话不变；其他账号类型原样传给 Starter，登录标识为
 * {@code {accountType}-{userId}}。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
public final class AccountTypes {

    /**
     * 默认账号体系：系统用户（{@code sys_user} 表），取值区分大小写
     */
    public static final String SYS_USER = "SYS_USER";

    private AccountTypes() {
    }

    /**
     * 规整账号类型，空白按默认账号体系处理
     *
     * @param accountType 账号类型
     * @return 规整后的账号类型，不为空
     */
    public static String normalize(String accountType) {
        return StrUtil.isBlank(accountType) ? SYS_USER : accountType;
    }

    /**
     * 是否为默认账号体系
     *
     * @param accountType 账号类型
     * @return true：系统用户；false：其他账号体系
     */
    public static boolean isSysUser(String accountType) {
        return SYS_USER.equals(normalize(accountType));
    }

    /**
     * 转换为 Starter 的账号类型
     *
     * @param accountType 账号类型
     * @return 默认账号体系返回 {@code null}，其余原样返回
     */
    public static String toStarterType(String accountType) {
        String normalized = normalize(accountType);
        return SYS_USER.equals(normalized) ? null : normalized;
    }

    /**
     * 构建账号标识
     *
     * @param accountType 账号类型
     * @param userId      账号 ID
     * @return 账号标识
     * @throws IllegalArgumentException 账号类型含有非法字符
     */
    public static AuthAccountId toAccountId(String accountType, Long userId) {
        return new AuthAccountId(toStarterType(accountType), userId);
    }

    /**
     * 生成登录标识
     *
     * @param accountType 账号类型
     * @param userId      账号 ID
     * @return 登录标识
     */
    public static String toLoginId(String accountType, Long userId) {
        return toAccountId(accountType, userId).toLoginId();
    }

    /**
     * 解析登录标识
     *
     * @param loginId 登录标识
     * @return 账号标识，登录标识为空或格式非法时返回 {@code null}
     */
    public static AuthAccountId parseLoginId(Object loginId) {
        if (loginId == null) {
            return null;
        }
        try {
            return AuthAccountId.parse(loginId.toString());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}

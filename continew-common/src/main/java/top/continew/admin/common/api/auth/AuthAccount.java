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

/**
 * 已通过认证或由账号体系重新加载的账号快照。
 *
 * <p>认证服务只依赖这里的通用字段，快照的具体类型由账号体系自己的登录处理器与
 * {@link AccountProvider} 决定。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
public interface AuthAccount {

    /**
     * 获取账号 ID
     *
     * @return 账号 ID，在同一账号类型内唯一
     */
    Long getId();

    /**
     * 获取用户名
     *
     * @return 会话展示用的用户名
     */
    String getUsername();

    /**
     * 获取昵称
     *
     * @return 会话展示用的昵称
     */
    String getNickname();

    /**
     * 获取凭证版本
     *
     * <p>登录锁内重新加载账号后与认证时的值比对，不一致说明认证期间凭证已变更（例如重置密码），
     * 本次登录会被拒绝。没有凭证概念的账号体系保持默认的 {@code null}。</p>
     *
     * @return 凭证版本，通过 {@link java.util.Objects#equals} 比对
     */
    default Object getCredentialVersion() {
        return null;
    }
}

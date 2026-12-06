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

package top.continew.admin.common.context;

/**
 * 已通过登录会话与令牌租户校验的账号身份。
 *
 * @param userId 用户 ID
 * @param tenantId 令牌所属租户，单租户模式为空
 * @author Charles7c
 * @since 5.0.0
 */
public record VerifiedAccount(Long userId, Long tenantId) {

    /**
     * 请求属性名。
     */
    public static final String ATTRIBUTE = "continew.auth.verifiedAccount";
}

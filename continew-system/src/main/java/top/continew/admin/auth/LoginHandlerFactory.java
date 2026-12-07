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

package top.continew.admin.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.LoginReq;
import top.continew.admin.common.api.auth.AccountTypes;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 登录处理器工厂
 *
 * @author KAI
 * @author Charles7c
 * @since 3.5.0
 */
@Component
public class LoginHandlerFactory {

    private final Map<HandlerKey, LoginHandler<? extends LoginReq>> handlerMap = new HashMap<>();

    @Autowired
    public LoginHandlerFactory(List<LoginHandler<? extends LoginReq>> handlers) {
        for (LoginHandler<? extends LoginReq> handler : handlers) {
            HandlerKey key = new HandlerKey(AccountTypes.normalize(handler.getAccountType()),
                handler.getAuthType());
            if (handlerMap.putIfAbsent(key, handler) != null) {
                throw new IllegalStateException("账号类型 [" + key.accountType() + "] 的认证类型 ["
                    + key.authType() + "] 存在多个登录处理器");
            }
        }
    }

    /**
     * 根据账号类型和认证类型获取
     *
     * @param accountType 账号类型，空白按系统用户处理
     * @param authType    认证类型
     * @return 认证处理器，该账号类型没有对应认证方式时返回 {@code null}
     */
    public LoginHandler<LoginReq> getHandler(String accountType, AuthTypeEnum authType) {
        return (LoginHandler<LoginReq>) handlerMap.get(new HandlerKey(AccountTypes.normalize(
            accountType), authType));
    }

    private record HandlerKey(String accountType, AuthTypeEnum authType) {
    }
}

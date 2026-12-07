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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.LoginReq;
import top.continew.admin.common.api.auth.AccountTypes;

import java.util.List;

/**
 * 登录处理器工厂测试：处理器按（账号类型，认证类型）索引。
 *
 * @author KAI
 * @since 5.0.0
 */
class LoginHandlerFactoryTest {

    @Test
    void shouldIndexHandlersByAccountTypeAndAuthType() {
        LoginHandler<LoginReq> sysAccount = handler("SYS_USER", AuthTypeEnum.ACCOUNT);
        LoginHandler<LoginReq> memberAccount = handler("MEMBER", AuthTypeEnum.ACCOUNT);
        LoginHandler<LoginReq> memberPhone = handler("MEMBER", AuthTypeEnum.PHONE);

        LoginHandlerFactory factory = new LoginHandlerFactory(List.of(sysAccount, memberAccount,
            memberPhone));

        assertSame(sysAccount, factory.getHandler("SYS_USER", AuthTypeEnum.ACCOUNT));
        assertSame(memberAccount, factory.getHandler("MEMBER", AuthTypeEnum.ACCOUNT));
        assertSame(memberPhone, factory.getHandler("MEMBER", AuthTypeEnum.PHONE));
    }

    @Test
    void shouldNotFallBackAcrossAccountTypes() {
        LoginHandler<LoginReq> sysPhone = handler("SYS_USER", AuthTypeEnum.PHONE);

        LoginHandlerFactory factory = new LoginHandlerFactory(List.of(sysPhone));

        assertNull(factory.getHandler("MEMBER", AuthTypeEnum.PHONE));
        assertNull(factory.getHandler("SYS_USER", AuthTypeEnum.EMAIL));
    }

    @Test
    void shouldTreatMissingAccountTypeAsSysUser() {
        LoginHandler<LoginReq> legacy = handler(null, AuthTypeEnum.ACCOUNT);

        LoginHandlerFactory factory = new LoginHandlerFactory(List.of(legacy));

        assertSame(legacy, factory.getHandler("SYS_USER", AuthTypeEnum.ACCOUNT));
        assertSame(legacy, factory.getHandler(null, AuthTypeEnum.ACCOUNT));
    }

    @Test
    @SuppressWarnings("unchecked")
    void handlersWithoutAnAccountTypeServeTheSysUser() {
        // 内置处理器不覆写 getAccountType，靠接口默认值归入系统用户
        LoginHandler<LoginReq> builtIn = mock(LoginHandler.class, Answers.CALLS_REAL_METHODS);

        assertEquals(AccountTypes.SYS_USER, builtIn.getAccountType());
    }

    @Test
    void shouldRejectDuplicateHandlersOfTheSameAccountTypeAndAuthType() {
        List<LoginHandler<? extends LoginReq>> handlers = List.of(handler("MEMBER",
            AuthTypeEnum.ACCOUNT), handler("MEMBER", AuthTypeEnum.ACCOUNT));

        assertThrows(IllegalStateException.class, () -> new LoginHandlerFactory(handlers));
    }

    @SuppressWarnings("unchecked")
    private static LoginHandler<LoginReq> handler(String accountType, AuthTypeEnum authType) {
        LoginHandler<LoginReq> handler = mock(LoginHandler.class);
        doReturn(authType).when(handler).getAuthType();
        doReturn(accountType).when(handler).getAccountType();
        return handler;
    }
}

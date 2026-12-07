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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import top.continew.starter.auth.refresh.token.api.AuthAccountId;

/**
 * 账号类型与登录标识换算测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class AccountTypesTest {

    @Test
    void shouldMapSysUserToDefaultAccountSystemWithPlainLoginId() {
        assertNull(AccountTypes.toStarterType("SYS_USER"));
        assertNull(AccountTypes.toStarterType(null));
        assertNull(AccountTypes.toStarterType(" "));
        assertEquals("1", AccountTypes.toLoginId("SYS_USER", 1L));
        assertEquals("1", AccountTypes.toLoginId(null, 1L));
    }

    @Test
    void shouldBuildCompositeLoginIdForOtherAccountTypes() {
        assertEquals("MEMBER", AccountTypes.toStarterType("MEMBER"));
        assertEquals("MEMBER-1", AccountTypes.toLoginId("MEMBER", 1L));
        assertEquals(new AuthAccountId("MEMBER", 1L), AccountTypes.toAccountId("MEMBER", 1L));
    }

    @Test
    void shouldRejectAccountTypeThatCannotBeSpliced() {
        assertThrows(IllegalArgumentException.class, () -> AccountTypes.toLoginId("ME-MBER", 1L));
        assertThrows(IllegalArgumentException.class, () -> AccountTypes.toLoginId("1MEMBER", 1L));
    }

    @Test
    void shouldParseLoginIdBackToAccount() {
        assertEquals(new AuthAccountId(null, 1L), AccountTypes.parseLoginId("1"));
        assertEquals(new AuthAccountId(null, 1L), AccountTypes.parseLoginId(1L));
        assertEquals(new AuthAccountId("MEMBER", 12L), AccountTypes.parseLoginId("MEMBER-12"));
    }

    @Test
    void shouldReturnNullWhenLoginIdIsMissingOrMalformed() {
        assertNull(AccountTypes.parseLoginId(null));
        assertNull(AccountTypes.parseLoginId(""));
        assertNull(AccountTypes.parseLoginId("MEMBER-x"));
        assertNull(AccountTypes.parseLoginId("not-a-login-id"));
    }

    @Test
    void shouldTellSysUserApartFromOtherAccountTypes() {
        assertTrue(AccountTypes.isSysUser("SYS_USER"));
        assertTrue(AccountTypes.isSysUser(null));
        assertFalse(AccountTypes.isSysUser("MEMBER"));
        assertEquals("SYS_USER", AccountTypes.normalize(""));
    }
}

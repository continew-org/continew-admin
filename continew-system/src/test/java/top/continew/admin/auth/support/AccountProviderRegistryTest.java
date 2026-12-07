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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import top.continew.admin.common.api.auth.AccountProvider;

import java.util.List;

/**
 * 账号体系注册表测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class AccountProviderRegistryTest {

    @Test
    void shouldIndexProvidersByAccountType() {
        AccountProvider sysUser = provider("SYS_USER");
        AccountProvider member = provider("MEMBER");

        AccountProviderRegistry registry = new AccountProviderRegistry(List.of(sysUser, member));

        assertSame(sysUser, registry.get("SYS_USER"));
        assertSame(member, registry.require("MEMBER"));
        assertEquals(List.of(sysUser, member), registry.list());
        assertTrue(registry.contains("MEMBER"));
        assertFalse(registry.contains("GHOST"));
        assertNull(registry.get("GHOST"));
    }

    @Test
    void shouldTreatBlankAccountTypeAsSysUser() {
        AccountProvider sysUser = provider("SYS_USER");

        AccountProviderRegistry registry = new AccountProviderRegistry(List.of(sysUser));

        assertSame(sysUser, registry.get(null));
        assertSame(sysUser, registry.require(" "));
    }

    @Test
    void shouldFailRequireForUnregisteredAccountType() {
        AccountProviderRegistry registry = new AccountProviderRegistry(List.of(provider(
            "SYS_USER")));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> registry.require("GHOST"));
        assertEquals("账号类型 [GHOST] 没有对应的 AccountProvider", exception.getMessage());
    }

    @Test
    void shouldRejectDuplicateAccountType() {
        List<AccountProvider> providers = List.of(provider("MEMBER"), provider("MEMBER"));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> new AccountProviderRegistry(providers));
        assertEquals("账号类型 [MEMBER] 存在多个 AccountProvider", exception.getMessage());
    }

    @Test
    void shouldRejectAccountTypeThatCannotFormALoginId() {
        List<AccountProvider> withDash = List.of(provider("ME-MBER"));
        List<AccountProvider> blank = List.of(provider(" "));
        List<AccountProvider> tooLong = List.of(provider("A".repeat(33)));

        assertThrows(IllegalArgumentException.class, () -> new AccountProviderRegistry(withDash));
        assertThrows(IllegalStateException.class, () -> new AccountProviderRegistry(blank));
        assertThrows(IllegalStateException.class, () -> new AccountProviderRegistry(tooLong));
    }

    private static AccountProvider provider(String accountType) {
        AccountProvider provider = mock(AccountProvider.class);
        when(provider.getAccountType()).thenReturn(accountType);
        return provider;
    }
}

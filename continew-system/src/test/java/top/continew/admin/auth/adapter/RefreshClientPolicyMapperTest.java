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

package top.continew.admin.auth.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import top.continew.admin.system.enums.ReplacedRangeEnum;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.starter.auth.refresh.token.enums.SessionReplacementScope;
import top.continew.starter.auth.refresh.token.model.RefreshClientPolicy;

/**
 * 客户端配置到认证会话策略的转换单元测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class RefreshClientPolicyMapperTest {

    @ParameterizedTest
    @EnumSource(ReplacedRangeEnum.class)
    void shouldMapEveryReplacedRangeExplicitly(ReplacedRangeEnum range) {
        SessionReplacementScope expected = switch (range) {
            case CURR_DEVICE_TYPE -> SessionReplacementScope.CURRENT_CLIENT_TYPE;
            case ALL_DEVICE_TYPE -> SessionReplacementScope.ALL_CLIENT_TYPES;
            case CURR_CLIENT_ID -> SessionReplacementScope.CURRENT_CLIENT_ID;
        };

        RefreshClientPolicy policy = RefreshClientPolicyMapper.from(client(range));

        assertEquals(expected, policy.replacementScope());
    }

    @Test
    void shouldKeepScopeEmptyWhenReplacedRangeIsNotConfigured() {
        assertNull(RefreshClientPolicyMapper.from(client(null)).replacementScope());
    }

    private ClientResp client(ReplacedRangeEnum range) {
        ClientResp client = new ClientResp();
        client.setClientId("web");
        client.setClientType("PC");
        client.setRefreshTokenTimeout(2_592_000L);
        client.setIsConcurrent(false);
        client.setMaxLoginCount(-1);
        client.setReplacedRange(range);
        return client;
    }
}

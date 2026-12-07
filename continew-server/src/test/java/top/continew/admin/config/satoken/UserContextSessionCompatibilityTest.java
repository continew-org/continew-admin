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

package top.continew.admin.config.satoken;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.json.SaJsonTemplate;
import cn.dev33.satoken.plugin.SaTokenPluginForJackson3;
import cn.dev33.satoken.session.SaSession;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import top.continew.admin.common.context.UserContext;

import java.util.Set;

/**
 * 账号级 Session 中 {@link UserContext} 的存量兼容测试。
 *
 * <p>Redis 里已有会话的 {@code UserContext} JSON 仍带 {@code clientId}、{@code clientType}，
 * 升级后必须经 Sa-Token 实际使用的 Jackson 3 JSON 模板与类型白名单
 * （{@code META-INF/satoken/sa-json-type.list}）照常反序列化。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
class UserContextSessionCompatibilityTest {

    private static final String LEGACY_SESSION_JSON = """
        {"@class":"cn.dev33.satoken.session.SaSession","createTime":1796623336242,
        "dataMap":{"@class":"java.util.concurrent.ConcurrentHashMap",
        "USER":{"@class":"top.continew.admin.common.context.UserContext",
        "permissions":["java.util.HashSet",["system:user:list"]],
        "roles":["java.util.HashSet",[]],"passwordExpirationDays":90,
        "clientType":"PC","clientId":"ef51c9a3e9046c4f2ea45142c8a8344a",
        "deptId":1,"id":1,"nickname":"管理员","passwordExpirationWarningDays":7,
        "passwordExpired":false,"pwdExpireDays":null,"pwdResetTime":null,
        "roleCodes":["java.util.HashSet",[]],"superAdmin":false,"tenantAdmin":false,
        "tenantId":0,"username":"admin"}},
        "historyTerminalCount":0,"id":"1","loginId":null,"loginType":null,
        "terminalList":["java.util.Vector",[]],"token":null,"type":null}
        """;

    private static SaJsonTemplate previousTemplate;

    @BeforeAll
    static void installJsonTemplate() {
        previousTemplate = SaManager.getSaJsonTemplate();
        new SaTokenPluginForJackson3().install();
    }

    @AfterAll
    static void restoreJsonTemplate() {
        SaManager.setSaJsonTemplate(previousTemplate);
    }

    @Test
    void shouldDeserializeLegacyContextCarryingClientFields() {
        SaSession session = (SaSession) SaManager.getSaSerializerTemplate().stringToObject(
            LEGACY_SESSION_JSON);

        UserContext context = session.getModel(SaSession.USER, UserContext.class);

        assertEquals(1L, context.getId());
        assertEquals("admin", context.getUsername());
        assertEquals(0L, context.getTenantId());
        assertEquals(Set.of("system:user:list"), context.getPermissions());
        // 存量上下文没有账号类型，按系统用户处理
        assertNull(context.getAccountType());
    }

    @Test
    void shouldNotWriteClientFieldsIntoNewSessionContext() {
        UserContext context = new UserContext(Set.of(), Set.of(), 90);
        context.setId(1L);
        context.setAccountType("MEMBER");
        SaSession session = new SaSession("MEMBER-1");
        session.set(SaSession.USER, context);

        String json = SaManager.getSaSerializerTemplate().objectToString(session);

        assertTrue(json.contains("\"accountType\":\"MEMBER\""));
        assertFalse(json.contains("clientId"));
        assertFalse(json.contains("clientType"));
    }
}

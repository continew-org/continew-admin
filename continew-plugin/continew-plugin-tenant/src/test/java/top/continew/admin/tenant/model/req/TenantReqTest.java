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

package top.continew.admin.tenant.model.req;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 租户创建或修改请求参数单元测试。
 *
 * <p>锁定主键与租户编码的服务端托管契约：外部 JSON 无法写入 id、code，序列化时也不回显；
 * 管理员用户名与密码是创建租户时的合法输入，仅更新路径由服务层拦截。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class TenantReqTest {

    @Test
    void shouldIgnoreServerManagedIdAndCodeInJson() throws Exception {
        JsonMapper json = new JsonMapper();

        TenantReq req = json.readValue(
            "{\"name\":\"测试租户\",\"id\":999,\"code\":\"forged-code\",\"packageId\":1}",
            TenantReq.class);

        assertEquals("测试租户", req.getName());
        assertNull(req.getId());
        assertNull(req.getCode());
    }

    @Test
    void shouldBindAdminCredentialsInJsonForCreate() throws Exception {
        JsonMapper json = new JsonMapper();

        TenantReq req = json.readValue("{\"adminUsername\":\"zhangsan\",\"adminPassword\":\"pwd\"}",
            TenantReq.class);

        assertEquals("zhangsan", req.getAdminUsername());
        assertEquals("pwd", req.getAdminPassword());
    }

    @Test
    void shouldNotSerializeServerManagedIdAndCode() throws Exception {
        JsonMapper json = new JsonMapper();
        TenantReq req = new TenantReq();
        req.setName("测试租户");
        req.setId(999L);
        req.setCode("forged-code");
        req.setAdminUsername("zhangsan");

        JsonNode node = json.readTree(json.writeValueAsString(req));

        assertTrue(node.has("name"));
        assertTrue(node.has("adminUsername"));
        assertFalse(node.has("id"));
        assertFalse(node.has("code"));
    }
}

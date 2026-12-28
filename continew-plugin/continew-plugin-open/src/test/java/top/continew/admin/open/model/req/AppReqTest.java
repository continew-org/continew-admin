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

package top.continew.admin.open.model.req;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 应用创建或修改请求参数单元测试。
 *
 * <p>锁定凭证字段的服务端托管契约：外部 JSON 无法写入 accessKey、secretKey，序列化时也不回显。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AppReqTest {

    @Test
    void shouldIgnoreServerManagedCredentialsInJson() throws Exception {
        JsonMapper json = new JsonMapper();

        AppReq req = json.readValue(
            "{\"name\":\"应用1\",\"accessKey\":\"forged-ak\",\"secretKey\":\"forged-sk\"}",
            AppReq.class);

        assertEquals("应用1", req.getName());
        assertNull(req.getAccessKey());
        assertNull(req.getSecretKey());
    }

    @Test
    void shouldNotSerializeServerManagedCredentials() throws Exception {
        JsonMapper json = new JsonMapper();
        AppReq req = new AppReq();
        req.setName("应用1");
        req.setAccessKey("forged-ak");
        req.setSecretKey("forged-sk");

        JsonNode node = json.readTree(json.writeValueAsString(req));

        assertTrue(node.has("name"));
        assertFalse(node.has("accessKey"));
        assertFalse(node.has("secretKey"));
    }
}

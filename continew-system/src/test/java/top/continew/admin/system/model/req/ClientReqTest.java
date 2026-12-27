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

package top.continew.admin.system.model.req;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * 客户端创建或修改请求参数单元测试。
 *
 * <p>锁定客户端 ID 的服务端托管契约：外部 JSON 无法写入 clientId。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class ClientReqTest {

    @Test
    void shouldIgnoreServerManagedClientIdInJson() throws Exception {
        JsonMapper json = new JsonMapper();

        ClientReq req = json.readValue("{\"clientType\":\"PC\",\"clientId\":\"forged-id\"}",
            ClientReq.class);

        assertEquals("PC", req.getClientType());
        assertNull(req.getClientId());
    }
}

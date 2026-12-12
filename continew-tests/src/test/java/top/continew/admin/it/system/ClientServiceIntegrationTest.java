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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.model.req.ClientReq;
import top.continew.admin.system.service.ClientService;

import java.util.List;
import java.util.Map;

/**
 * 客户端 Service 集成测试（L2）
 *
 * <p>
 * 聚焦修改客户端时访问边界字段的落库语义：未提交的字段保持原值，提交空列表清除规则，客户端标识
 * 提交空串时写入 NULL（唯一索引 uk_client_key 含该列，空串之间会互相冲突）。字段更新策略只有
 * 落库后才可观测。
 * </p>
 * <p>
 * 探针客户端按 client_id 唯一命名（it_client_ 前缀）并在用例后物理清理。
 * </p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class ClientServiceIntegrationTest extends BaseIntegrationTest {

    private final String probeClientId = "it_client_" + System.nanoTime();
    private final String probeClientKey = "it-client-" + System.nanoTime();

    @Autowired
    private ClientService clientService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void removeProbeData() {
        jdbcTemplate.update("DELETE FROM sys_client WHERE client_id = ?", probeClientId);
    }

    /**
     * 只改名称时，未提交的访问边界字段与客户端标识保持原值
     */
    @Test
    void omittedBoundaryFieldsKeepTheirValues() {
        Long id = insertProbeClient();
        ClientReq req = new ClientReq();
        req.setName("边界探针改名");

        clientService.update(req, id);

        Map<String, Object> row = readProbeClient();
        assertThat(row.get("name")).isEqualTo("边界探针改名");
        assertThat(row.get("client_key")).isEqualTo(probeClientKey);
        assertThat(row.get("deny_path")).asString().contains("/system/**");
        assertThat(row.get("ip_whitelist")).asString().contains("203.0.113.0/24");
        assertThat(row.get("strict_client_binding")).isEqualTo(true);
    }

    /**
     * 提交空列表清除规则，客户端标识提交空串时写入 NULL
     */
    @Test
    void emptyValuesClearBoundaryAndWriteNullClientKey() {
        Long id = insertProbeClient();
        ClientReq req = new ClientReq();
        req.setClientKey("");
        req.setDenyPath(List.of());
        req.setIpWhitelist(List.of());
        req.setStrictClientBinding(false);

        clientService.update(req, id);

        Map<String, Object> row = readProbeClient();
        assertThat(row.get("client_key")).as("清除后应为 NULL，空串会占用唯一索引").isNull();
        assertThat(row.get("deny_path")).asString().isEqualTo("[]");
        assertThat(row.get("ip_whitelist")).asString().isEqualTo("[]");
        assertThat(row.get("strict_client_binding")).isEqualTo(false);
    }

    /**
     * 插入带访问边界的探针客户端
     *
     * @return 客户端主键
     */
    private Long insertProbeClient() {
        jdbcTemplate.update("INSERT INTO sys_client (client_id, name, client_key, client_type, "
            + "auth_type, deny_path, ip_whitelist, strict_client_binding, create_user, "
            + "create_time) VALUES (?, '边界探针', ?, 'PC', '[\"ACCOUNT\"]', '[\"/system/**\"]', "
            + "'[\"203.0.113.0/24\"]', b'1', 1, NOW())", probeClientId, probeClientKey);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_client WHERE client_id = ?",
            Long.class, probeClientId);
    }

    private Map<String, Object> readProbeClient() {
        return jdbcTemplate.queryForMap("SELECT name, client_key, deny_path, ip_whitelist, "
            + "strict_client_binding FROM sys_client WHERE client_id = ?", probeClientId);
    }
}

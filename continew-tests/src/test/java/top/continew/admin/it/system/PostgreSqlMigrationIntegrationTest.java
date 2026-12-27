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

import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * PostgreSQL Liquibase 全量建库与旧库升级集成测试
 *
 * <p>
 * 在真实 PostgreSQL 17 临时库执行 PostgreSQL 变更集，校验全量结构及数据种子、消息日志个人
 * 删除状态旧库升级与前置条件、数据权限增量变更集重放及幂等性。测试仅启用 PostgreSQL 变更集
 * 清单，不改变运行期 MySQL 数据源与 Liquibase 配置。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class PostgreSqlMigrationIntegrationTest {

    private static final String DATABASE = "postgres";
    private static final String USERNAME = "postgres";
    private static final String PASSWORD = "qa_pg_password";
    private static final String MASTER_CHANGELOG =
        "db/changelog/db.changelog-master-postgresql.yaml";
    private static final String PRODUCTION_MASTER_CHANGELOG =
        "db/changelog/db.changelog-master.yaml";
    private static final String MAIN_TABLE_FILE = "db/changelog/postgresql/main_table.sql";
    private static final String MESSAGE_LOG_CHANGESET_ID = "message-log-deleted-postgresql";
    private static final String ENCRYPTED_FIELD_CHANGESET_ID =
        "data-permission-encrypted-field-postgresql";
    private static final String DEPT_RESOURCE_CHANGESET_ID =
        "data-permission-dept-resource-postgresql";
    private static final String FIELD_WRITABLE_CHANGESET_ID =
        "data-permission-field-writable-postgresql";
    private static final String AUTHOR = "charles7c";

    @Container
    private static final GenericContainer<?> POSTGRES = new GenericContainer<>(
        DockerImageName.parse("postgres:17-alpine")).withEnv("POSTGRES_PASSWORD", PASSWORD)
        .withEnv("POSTGRES_DB", DATABASE)
        .withExposedPorts(5432);

    @Test
    void shouldApplyFullChangelogAndSeedDataOnFreshDatabase() throws Exception {
        assertThat(commentedPostgresqlIncludes()).as("测试清单必须与生产 master 的 PostgreSQL 注释保持一致")
            .isNotEmpty()
            .doesNotContain("db/changelog/mysql/main_table.sql");
        assertThat(enabledIncludes(MASTER_CHANGELOG)).isEqualTo(commentedPostgresqlIncludes());

        withDatabase(jdbcUrl -> {
            updateSchema(jdbcUrl);
            JdbcTemplate jdbc = jdbcTemplate(jdbcUrl);

            assertThat(countChangesets(jdbc)).as("PostgreSQL 全量变更集应全部执行成功").isEqualTo(30);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM databasechangelog WHERE filename LIKE 'db/changelog/postgresql/%'",
                Integer.class)).isEqualTo(30);
            assertThat(jdbc.queryForList("SELECT resource_key FROM sys_data_resource ORDER BY id",
                String.class)).containsExactly("system.user", "system.dept");
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM sys_data_resource_field",
                Integer.class)).isEqualTo(18);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_resource_field WHERE resource_id = 1 "
                    + "AND field_key IN ('phone', 'email') AND encrypted = TRUE "
                    + "AND operators = 'EQ,NE,IN,NOT_IN'",
                Integer.class)).as("加密字段标记与运算符限制应正确").isEqualTo(2);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_resource_field WHERE writable = FALSE",
                Integer.class)).as("用户与部门的系统维护字段应标记不可写").isEqualTo(6);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_data_resource_field WHERE encrypted = TRUE "
                    + "AND writable = FALSE",
                Integer.class)).isZero();
            assertThat(jdbc.queryForList(
                "SELECT permission FROM sys_menu WHERE id IN (1039, 1057, 1058, 1059, 1060) "
                    + "ORDER BY id",
                String.class)).containsExactly("system:role:dataPermission", "system:dataRule:list",
                    "system:dataRule:create", "system:dataRule:update", "system:dataRule:delete");
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_menu WHERE id = 1216 "
                    + "AND permission = 'system:smsConfig:export'",
                Integer.class)).isEqualTo(1);
            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted"))
                .as("消息日志应增加 is_deleted 列").isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT data_type FROM information_schema.columns WHERE table_schema = current_schema() "
                    + "AND table_name = 'sys_message_log' AND column_name = 'is_deleted'",
                String.class)).isEqualTo("boolean");
        });
    }

    @Test
    void shouldUpgradeLegacyMessageLogSchemaAndKeepCurrentSchemaIdempotent() throws Exception {
        withDatabase(jdbcUrl -> {
            updateSchema(jdbcUrl);
            JdbcTemplate jdbc = jdbcTemplate(jdbcUrl);
            int appliedCount = countChangesets(jdbc);
            String appliedChecksum = changesetChecksum(jdbc, MESSAGE_LOG_CHANGESET_ID);
            assertThat(appliedChecksum).isNotBlank();

            jdbc.execute("ALTER TABLE \"sys_message_log\" DROP COLUMN \"is_deleted\"");
            jdbc.update(
                "DELETE FROM databasechangelog WHERE id = ? AND author = ? AND filename = ?",
                MESSAGE_LOG_CHANGESET_ID, AUTHOR, MAIN_TABLE_FILE);
            jdbc.update(
                "INSERT INTO \"sys_message_log\" (\"message_id\", \"user_id\", \"read_time\") "
                    + "VALUES (?, ?, NOW())",
                990001L, 1L);
            jdbc.update(
                "INSERT INTO \"sys_message_log\" (\"message_id\", \"user_id\", \"read_time\") "
                    + "VALUES (?, ?, NULL)",
                990002L, 1L);
            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted")).isZero();

            updateSchema(jdbcUrl);

            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted")).isEqualTo(1);
            assertThat(countChangesets(jdbc)).as("升级只补登新增变更集，不应改变变更集总数")
                .isEqualTo(appliedCount);
            assertThat(changesetChecksum(jdbc, MESSAGE_LOG_CHANGESET_ID))
                .as("重放后的校验和必须与当前变更一致").isEqualTo(appliedChecksum);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"sys_message_log\" WHERE \"message_id\" = 990001 "
                    + "AND \"is_deleted\" = FALSE AND \"read_time\" IS NOT NULL",
                Integer.class)).as("旧日志行升级后保留且默认为未删除").isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"sys_message_log\" WHERE \"message_id\" = 990002 "
                    + "AND \"is_deleted\" = FALSE AND \"read_time\" IS NULL",
                Integer.class)).as("旧未读日志行升级后保留读取时间为空").isEqualTo(1);

            updateSchema(jdbcUrl);
            assertThat(countChangesets(jdbc)).isEqualTo(appliedCount);
            assertThat(changesetChecksum(jdbc, MESSAGE_LOG_CHANGESET_ID))
                .isEqualTo(appliedChecksum);
            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted")).isEqualTo(1);

            // DDL 成功但变更集登记丢失：列已存在时前置条件应阻止重复 DDL 并保留数据
            jdbc.update(
                "DELETE FROM databasechangelog WHERE id = ? AND author = ? AND filename = ?",
                MESSAGE_LOG_CHANGESET_ID, AUTHOR, MAIN_TABLE_FILE);
            jdbc.update("UPDATE \"sys_message_log\" SET \"is_deleted\" = TRUE "
                + "WHERE \"message_id\" = 990001");
            updateSchema(jdbcUrl);
            assertThat(countChangesets(jdbc)).isEqualTo(appliedCount - 1);
            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted")).isEqualTo(1);
            assertThat(jdbc.queryForObject(
                "SELECT \"is_deleted\" FROM \"sys_message_log\" WHERE \"message_id\" = 990001",
                Boolean.class)).as("前置条件跳过不得重建列或重置个人删除状态").isTrue();
            updateSchema(jdbcUrl);
            assertThat(countChangesets(jdbc)).isEqualTo(appliedCount - 1);
            assertThat(columnCount(jdbc, "sys_message_log", "is_deleted")).isEqualTo(1);
        });
    }

    @Test
    void shouldReplayDataPermissionIncrementalChangesets() throws Exception {
        withDatabase(jdbcUrl -> {
            updateSchema(jdbcUrl);
            JdbcTemplate jdbc = jdbcTemplate(jdbcUrl);
            final int appliedCount = countChangesets(jdbc);
            Map<String, String> checksumsBefore = new LinkedHashMap<>();
            for (String id : List.of(ENCRYPTED_FIELD_CHANGESET_ID, DEPT_RESOURCE_CHANGESET_ID,
                FIELD_WRITABLE_CHANGESET_ID)) {
                checksumsBefore.put(id, changesetChecksum(jdbc, id));
            }
            assertThat(checksumsBefore.values()).allSatisfy(checksum -> assertThat(checksum)
                .isNotBlank());

            // 模拟仅执行到 data-permission-resource-data 的旧库结构
            jdbc.execute("ALTER TABLE \"sys_data_resource_field\" DROP COLUMN \"writable\"");
            jdbc.execute("ALTER TABLE \"sys_data_resource_field\" DROP COLUMN \"encrypted\"");
            jdbc.update("UPDATE \"sys_data_resource_field\" SET \"operators\" = 'EQ,NE,LIKE,IN' "
                + "WHERE \"resource_id\" = 1 AND \"field_key\" IN ('phone', 'email')");
            jdbc.update("DELETE FROM \"sys_data_resource_field\" WHERE \"resource_id\" = 2");
            jdbc.update("DELETE FROM \"sys_data_resource\" WHERE \"id\" = 2");
            for (String id : checksumsBefore.keySet()) {
                jdbc.update(
                    "DELETE FROM databasechangelog WHERE id = ? AND author = ? AND filename = ?",
                    id, AUTHOR, MAIN_TABLE_FILE);
            }
            assertThat(columnCount(jdbc, "sys_data_resource_field", "encrypted")).isZero();
            assertThat(columnCount(jdbc, "sys_data_resource_field", "writable")).isZero();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM \"sys_data_resource\"",
                Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM \"sys_data_resource_field\"",
                Integer.class)).isEqualTo(10);

            updateSchema(jdbcUrl);

            assertThat(countChangesets(jdbc)).isEqualTo(appliedCount);
            for (Map.Entry<String, String> entry : checksumsBefore.entrySet()) {
                assertThat(changesetChecksum(jdbc, entry.getKey()))
                    .as("重放 %s 的校验和必须与当前变更一致", entry.getKey())
                    .isEqualTo(entry.getValue());
            }
            assertThat(columnCount(jdbc, "sys_data_resource_field", "encrypted")).isEqualTo(1);
            assertThat(columnCount(jdbc, "sys_data_resource_field", "writable")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM \"sys_data_resource\"",
                Integer.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM \"sys_data_resource_field\"",
                Integer.class)).isEqualTo(18);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"sys_data_resource_field\" WHERE resource_id = 1 "
                    + "AND field_key IN ('phone', 'email') AND encrypted = TRUE "
                    + "AND operators = 'EQ,NE,IN,NOT_IN'",
                Integer.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM \"sys_data_resource_field\" WHERE writable = FALSE",
                Integer.class)).isEqualTo(6);

            updateSchema(jdbcUrl);
            assertThat(countChangesets(jdbc)).isEqualTo(appliedCount);
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM \"sys_data_resource_field\"",
                Integer.class)).isEqualTo(18);
        });
    }

    private void withDatabase(SqlConsumer consumer) throws Exception {
        String databaseName = "qa_pg_migration_" + System.nanoTime();
        String adminUrl = jdbcUrl(DATABASE);
        try (Connection connection = DriverManager.getConnection(adminUrl, USERNAME, PASSWORD);
            Statement statement = connection.createStatement()) {
            statement.execute("CREATE DATABASE \"" + databaseName + "\"");
        }
        try {
            consumer.accept(jdbcUrl(databaseName));
        } finally {
            try (Connection connection = DriverManager.getConnection(adminUrl, USERNAME, PASSWORD);
                Statement statement = connection.createStatement()) {
                statement.execute("DROP DATABASE IF EXISTS \"" + databaseName
                    + "\" WITH (FORCE)");
            }
        }
    }

    private String jdbcUrl(String databaseName) {
        return "jdbc:postgresql://" + POSTGRES.getHost() + ":" + POSTGRES.getMappedPort(5432)
            + "/" + databaseName;
    }

    private JdbcTemplate jdbcTemplate(String jdbcUrl) {
        return new JdbcTemplate(new DriverManagerDataSource(jdbcUrl, USERNAME, PASSWORD));
    }

    private void updateSchema(String jdbcUrl) throws Exception {
        try (Connection connection = DriverManager.getConnection(jdbcUrl, USERNAME, PASSWORD)) {
            Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (Liquibase liquibase = new Liquibase(MASTER_CHANGELOG,
                new ClassLoaderResourceAccessor(), database)) {
                liquibase.update();
            }
        }
    }

    private static int countChangesets(JdbcTemplate jdbcTemplate) {
        Integer count = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM databasechangelog",
            Integer.class);
        return count == null ? 0 : count;
    }

    private static String changesetChecksum(JdbcTemplate jdbcTemplate, String changesetId) {
        return jdbcTemplate.queryForObject(
            "SELECT md5sum FROM databasechangelog WHERE id = ? AND author = ? AND filename = ?",
            String.class, changesetId, AUTHOR, MAIN_TABLE_FILE);
    }

    private static int columnCount(JdbcTemplate jdbcTemplate, String tableName,
        String columnName) {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = current_schema() "
                + "AND table_name = ? AND column_name = ?",
            Integer.class, tableName, columnName);
        return count == null ? 0 : count;
    }

    private static List<String> commentedPostgresqlIncludes() throws IOException {
        return readResource(PRODUCTION_MASTER_CHANGELOG).lines()
            .map(String::trim)
            .filter(line -> line.startsWith("#") && line.contains("file:"))
            .map(PostgreSqlMigrationIntegrationTest::includeFile)
            .toList();
    }

    private static List<String> enabledIncludes(String resourcePath) throws IOException {
        return readResource(resourcePath).lines()
            .map(String::trim)
            .filter(line -> !line.startsWith("#") && line.contains("file:"))
            .map(PostgreSqlMigrationIntegrationTest::includeFile)
            .toList();
    }

    private static String includeFile(String line) {
        return line.substring(line.indexOf("file:") + "file:".length()).trim();
    }

    private static String readResource(String resourcePath) throws IOException {
        try (InputStream inputStream = Thread.currentThread().getContextClassLoader()
            .getResourceAsStream(resourcePath)) {
            assertThat(inputStream).as("资源 %s 应存在", resourcePath).isNotNull();
            return new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @FunctionalInterface
    private interface SqlConsumer {

        void accept(String jdbcUrl) throws Exception;
    }
}

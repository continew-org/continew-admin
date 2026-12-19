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

import com.zaxxer.hikari.HikariDataSource;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;

import java.sql.Connection;
import javax.sql.DataSource;

/**
 * 消息日志个人删除状态 Liquibase 升级集成测试
 *
 * <p>
 * 在独立临时库执行当前 changelog 后，移除 {@code sys_message_log.is_deleted} 列与对应
 * {@code DATABASECHANGELOG} 记录并保留旧格式消息日志，模拟近期发布版及 {@code #369} 前形态的
 * 旧库结构（该表此前未变更）再次升级；校验只重放新增增量变更集、旧行保留且默认未删除、
 * 校验和与已执行当前变更的库一致，并且已是最新结构时重复执行无副作用。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class MessageLogMigrationIntegrationTest extends BaseIntegrationTest {

    private static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
    private static final String CHANGESET_ID = "message-log-deleted-mysql";
    private static final String CHANGESET_AUTHOR = "charles7c";
    private static final String CHANGESET_FILE = "db/changelog/mysql/main_table.sql";

    @Autowired
    private DataSource dataSource;

    @Test
    void shouldUpgradeLegacyMessageLogSchemaAndKeepCurrentSchemaIdempotent() throws Exception {
        HikariDataSource hikari = dataSource.unwrap(HikariDataSource.class);
        String databaseName = "qa_msg_migration_" + System.nanoTime();
        String rawUrl = hikari.getJdbcUrl().replaceFirst("^jdbc:p6spy:", "jdbc:");
        String tempUrl = replaceDatabase(rawUrl, databaseName);
        String rootUser = "root";
        executeAsRoot(rawUrl, rootUser, hikari.getPassword(),
            "CREATE DATABASE `" + databaseName
                + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci");
        try {
            updateSchema(tempUrl, rootUser, hikari.getPassword());
            JdbcTemplate tempJdbc =
                new JdbcTemplate(new DriverManagerDataSource(tempUrl, rootUser,
                    hikari.getPassword()));
            long appliedCount = countChangesets(tempJdbc);
            String appliedChecksum = changesetChecksum(tempJdbc);
            assertThat(appliedChecksum).as("新变更集应已登记实际校验和").isNotBlank();

            // 模拟旧库：移除新增列与变更集记录，保留旧格式日志行（不同历史版本该表结构一致）
            tempJdbc.execute("ALTER TABLE `sys_message_log` DROP COLUMN `is_deleted`");
            tempJdbc.update("DELETE FROM `DATABASECHANGELOG` WHERE `ID` = ? AND `AUTHOR` = ? "
                + "AND `FILENAME` = ?", CHANGESET_ID, CHANGESET_AUTHOR, CHANGESET_FILE);
            tempJdbc.update("INSERT INTO `sys_message_log` (`message_id`, `user_id`, `read_time`, "
                + "`tenant_id`) VALUES (?, ?, NOW(), 0)", 990001L, 1L);
            tempJdbc.update("INSERT INTO `sys_message_log` (`message_id`, `user_id`, `read_time`, "
                + "`tenant_id`) VALUES (?, ?, NULL, 0)", 990002L, 1L);
            assertThat(columnCount(tempJdbc)).as("旧库不应存在 is_deleted 列").isZero();

            updateSchema(tempUrl, rootUser, hikari.getPassword());

            assertThat(columnCount(tempJdbc)).as("升级后应补回 is_deleted 列").isEqualTo(1);
            assertThat(countChangesets(tempJdbc)).as("升级只补登新增变更集，不应改变变更集总数")
                .isEqualTo(appliedCount);
            assertThat(changesetChecksum(tempJdbc)).as("重放后的校验和必须与当前变更一致")
                .isEqualTo(appliedChecksum);
            assertThat(tempJdbc.queryForObject(
                "SELECT COUNT(*) FROM `sys_message_log` WHERE `message_id` = 990001 "
                    + "AND `is_deleted` = 0 AND `read_time` IS NOT NULL",
                Long.class)).as("旧日志行升级后保留且默认为未删除").isEqualTo(1L);
            assertThat(tempJdbc.queryForObject(
                "SELECT COUNT(*) FROM `sys_message_log` WHERE `message_id` = 990002 "
                    + "AND `is_deleted` = 0 AND `read_time` IS NULL",
                Long.class)).as("旧未读日志行升级后保留读取时间为空").isEqualTo(1L);

            // 已执行当前变更的库再次升级：不重放、不改校验和、不改变更集数量
            updateSchema(tempUrl, rootUser, hikari.getPassword());
            assertThat(countChangesets(tempJdbc)).isEqualTo(appliedCount);
            assertThat(changesetChecksum(tempJdbc)).isEqualTo(appliedChecksum);
            assertThat(columnCount(tempJdbc)).isEqualTo(1);

            // DDL 成功但变更集登记丢失：列已存在时前置条件应阻止重复 DDL 并保留数据
            tempJdbc.update("DELETE FROM `DATABASECHANGELOG` WHERE `ID` = ? AND `AUTHOR` = ? "
                + "AND `FILENAME` = ?", CHANGESET_ID, CHANGESET_AUTHOR, CHANGESET_FILE);
            tempJdbc.update("UPDATE `sys_message_log` SET `is_deleted` = 1 "
                + "WHERE `message_id` = 990001");
            updateSchema(tempUrl, rootUser, hikari.getPassword());
            assertThat(countChangesets(tempJdbc)).isEqualTo(appliedCount - 1);
            assertThat(columnCount(tempJdbc)).isEqualTo(1);
            assertThat(tempJdbc.queryForObject(
                "SELECT `is_deleted` FROM `sys_message_log` WHERE `message_id` = 990001",
                Integer.class)).as("前置条件跳过不得重建列或重置个人删除状态").isEqualTo(1);
            updateSchema(tempUrl, rootUser, hikari.getPassword());
            assertThat(countChangesets(tempJdbc)).isEqualTo(appliedCount - 1);
            assertThat(columnCount(tempJdbc)).isEqualTo(1);
        } finally {
            executeAsRoot(rawUrl, rootUser, hikari.getPassword(),
                "DROP DATABASE IF EXISTS `" + databaseName + "`");
        }
    }

    private void executeAsRoot(String jdbcUrl, String username, String password, String sql)
        throws Exception {
        try (Connection connection = java.sql.DriverManager.getConnection(jdbcUrl, username,
            password); java.sql.Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private void updateSchema(String jdbcUrl, String username, String password) throws Exception {
        try (Connection connection = java.sql.DriverManager.getConnection(jdbcUrl, username,
            password)) {
            Database database = DatabaseFactory.getInstance()
                .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            try (Liquibase liquibase = new Liquibase(CHANGELOG,
                new ClassLoaderResourceAccessor(), database)) {
                liquibase.update();
            }
        }
    }

    private long countChangesets(JdbcTemplate jdbcTemplate) {
        return jdbcTemplate.queryForObject("SELECT COUNT(*) FROM `DATABASECHANGELOG`", Long.class);
    }

    private String changesetChecksum(JdbcTemplate jdbcTemplate) {
        return jdbcTemplate.queryForObject("SELECT `MD5SUM` FROM `DATABASECHANGELOG` "
            + "WHERE `ID` = ? AND `AUTHOR` = ? AND `FILENAME` = ?", String.class, CHANGESET_ID,
            CHANGESET_AUTHOR, CHANGESET_FILE);
    }

    private int columnCount(JdbcTemplate jdbcTemplate) {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = DATABASE() "
                + "AND table_name = 'sys_message_log' AND column_name = 'is_deleted'",
            Integer.class);
        return count == null ? 0 : count;
    }

    private String replaceDatabase(String jdbcUrl, String databaseName) {
        int schemeEnd = jdbcUrl.indexOf("://");
        int pathStart = jdbcUrl.indexOf('/', schemeEnd + 3);
        int queryStart = jdbcUrl.indexOf('?', pathStart);
        String prefix = jdbcUrl.substring(0, pathStart + 1);
        String suffix = queryStart >= 0 ? jdbcUrl.substring(queryStart) : "";
        return prefix + databaseName + suffix;
    }
}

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

import org.junit.jupiter.api.Test;
import top.continew.admin.it.BaseIntegrationTest;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 数据入口分类矩阵覆盖测试。
 *
 * <p>
 * 矩阵以服务操作/调用目的为主键，登记资源、功能权限、对象边界、字段策略、例外与用例。
 * 默认状态下每个真实 Handler 必须且只能出现一次；调度启用状态与内部调用单独登记，
 * 新增未分类路由或矩阵漏项都会使测试失败。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class EntryClassificationMatrixTest extends BaseIntegrationTest {

    private static final Path MATRIX_PATH = Path.of(
        "src/test/resources/data-permission/entry-matrix.tsv");
    private static final Path ROUTE_PATH = Path.of(
        "src/test/resources/data-permission/route-inventory.txt");
    private static final String DEFAULT_STATE = "默认";
    private static final String DISABLED_STATE = "调度禁用";
    private static final String ENABLED_STATE = "调度启用";
    private static final String INTERNAL_STATE = "内部调用";

    @Test
    void everyDefaultRouteIsClassifiedExactlyOnce() throws IOException {
        List<String> lines = Files.readAllLines(MATRIX_PATH);
        assertThat(lines).isNotEmpty();
        String[] header = lines.get(0).split("\t", -1);
        assertThat(header).containsExactly("操作ID", "服务操作/调用目的", "入口(Handler#method)",
            "插件状态", "资源", "功能权限", "对象边界", "字段策略", "例外", "用例");

        List<String> defaultEntries = new ArrayList<>();
        List<String> enabledEntries = new ArrayList<>();
        List<String> internalEntries = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> seenIds = new HashSet<>();
        for (String line : lines.subList(1, lines.size())) {
            String[] row = line.split("\t", -1);
            assertThat(row).as("矩阵列数：%s", line).hasSize(header.length);
            assertThat(row[3]).as("插件状态：%s", line).isIn(DEFAULT_STATE, DISABLED_STATE,
                ENABLED_STATE, INTERNAL_STATE);
            for (int i = 0; i < row.length; i++) {
                assertThat(row[i]).as("矩阵单元格不得为空：%s", line).isNotBlank();
            }
            assertThat(seenIds.add(row[0])).as("操作ID重复登记：%s", row[0]).isTrue();
            for (String entry : row[2].split(";")) {
                String handler = entry.trim();
                assertThat(handler).as("入口不得为空：%s", line).isNotBlank();
                assertThat(seen.add(handler)).as("入口重复登记：%s", handler).isTrue();
                switch (row[3]) {
                    case ENABLED_STATE -> enabledEntries.add(handler);
                    case INTERNAL_STATE -> internalEntries.add(handler);
                    default -> defaultEntries.add(handler);
                }
            }
        }

        Set<String> actualHandlers = new HashSet<>();
        for (String line : Files.readAllLines(ROUTE_PATH)) {
            if (line.isBlank()) {
                continue;
            }
            int arrow = line.indexOf(" -> ");
            assertThat(arrow).as("路由基线缺少处理入口：%s", line).isGreaterThan(-1);
            actualHandlers.add(line.substring(arrow + 4));
        }
        assertThat(defaultEntries).as("默认与调度禁用入口必须覆盖全部实际 Handler")
            .containsExactlyInAnyOrderElementsOf(actualHandlers);
        assertThat(internalEntries).containsExactly(
            "internal:DeptUserPolicyLockTargetResolver#resolve");
        assertThat(enabledEntries).containsExactlyInAnyOrder("JobController#page",
            "JobController#listGroup", "JobController#create", "JobController#update",
            "JobController#updateStatus", "JobController#delete", "JobController#trigger",
            "JobLogController#page", "JobLogController#stop", "JobLogController#retry");
    }
}

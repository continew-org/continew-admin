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

package top.continew.admin.it.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.tenant.model.req.PackageReq;
import top.continew.admin.tenant.service.PackageService;
import top.continew.starter.core.exception.BadRequestException;

import java.util.ArrayList;
import java.util.List;

/**
 * 套餐创建与菜单校验失败回滚集成测试（L2）
 *
 * <p>
 * 校验套餐保存先于菜单关联校验执行时，任一菜单校验失败都必须回滚已写入的套餐记录，
 * 且不留下任何套餐菜单关联；合法套餐创建成功作为对照。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class PackageCreateRollbackIntegrationTest extends BaseIntegrationTest {

    private final String suffix = String.valueOf(System.nanoTime());
    private final List<String> createdNames = new ArrayList<>();

    @Autowired
    private PackageService packageService;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void removeProbeData() {
        for (String name : createdNames) {
            List<Long> ids = jdbcTemplate.queryForList(
                "SELECT id FROM tenant_package WHERE name = ?", Long.class, name);
            ids.forEach(id -> jdbcTemplate.update(
                "DELETE FROM tenant_package_menu WHERE package_id = ?", id));
            jdbcTemplate.update("DELETE FROM tenant_package WHERE name = ?", name);
        }
    }

    @Test
    void createShouldRollbackPackageAndMenuRelationsWhenMenuIsDuplicate() {
        PackageReq req = reqOf("qa_dup_" + suffix, List.of(1000L, 1000L));
        createdNames.add(req.getName());

        assertThatThrownBy(() -> createAsOperator(req))
            .isInstanceOf(BadRequestException.class)
            .hasMessage("套餐菜单不能包含重复菜单");

        assertPackageResidueAbsent(req.getName());
    }

    @Test
    void createShouldRollbackPackageAndMenuRelationsWhenMenuMissing() {
        PackageReq req = reqOf("qa_missing_" + suffix, List.of(1000L, 999999999L));
        createdNames.add(req.getName());

        assertThatThrownBy(() -> createAsOperator(req))
            .isInstanceOf(BadRequestException.class)
            .hasMessage("套餐菜单包含不存在或不允许分配的菜单");

        assertPackageResidueAbsent(req.getName());
    }

    @Test
    void createShouldPersistPackageAndMenuRelationsWhenMenusValid() {
        PackageReq req = reqOf("qa_valid_" + suffix, List.of(1000L, 1010L));
        createdNames.add(req.getName());

        Long id = createAsOperator(req);

        assertThat(id).isNotNull();
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM tenant_package WHERE id = ? AND name = ?", Long.class, id,
            req.getName())).isEqualTo(1L);
        assertThat(jdbcTemplate.queryForList(
            "SELECT menu_id FROM tenant_package_menu WHERE package_id = ? ORDER BY menu_id",
            Long.class, id)).containsExactly(1000L, 1010L);
    }

    private Long createAsOperator(PackageReq req) {
        UserContext operator = new UserContext();
        operator.setId(1L);
        UserContextHolder.setContext(operator, false);
        try {
            return packageService.create(req);
        } finally {
            UserContextHolder.clearContext();
        }
    }

    private void assertPackageResidueAbsent(String name) {
        List<Long> packageIds = jdbcTemplate.queryForList(
            "SELECT id FROM tenant_package WHERE name = ?", Long.class, name);
        assertThat(packageIds).as("菜单校验失败后不应残留套餐记录").isEmpty();
        assertThat(jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM tenant_package_menu WHERE package_id IN (SELECT id FROM tenant_package WHERE name = ?)",
            Long.class, name)).as("菜单校验失败后不应残留套餐菜单关联").isZero();
    }

    private PackageReq reqOf(String name, List<Long> menuIds) {
        PackageReq req = new PackageReq();
        req.setName(name);
        req.setMenuIds(menuIds);
        return req;
    }
}

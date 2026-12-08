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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.tenant.model.req.TenantReq;
import top.continew.admin.tenant.service.TenantService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 套餐菜单上限单源收敛集成测试
 *
 * <p>
 * 构造内置租户管理员角色携带真实套餐外菜单（3000）的历史脏数据，启动清理后断言：管理员角色
 * 菜单被重置为套餐菜单，{@code listCurrentTenantMenuIds} 不再包含该菜单，非内置角色提交真实
 * 套餐外菜单被拒绝。用的是存在菜单而非不存在 ID，确保拒绝原因确实来自套餐上限。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class TenantPackageMenuConvergenceIntegrationTest extends BaseIntegrationTest {

    private static final List<Long> PACKAGE_MENU_IDS = List.of(1000L, 1010L, 1011L, 1012L, 1013L);
    private static final Long OVER_PACKAGE_MENU_ID = 3000L;

    private final String suffix = String.valueOf(System.nanoTime());
    private final Long tenantId = 990000000000000000L
        + Math.floorMod(System.nanoTime(), 1_000_000_000L);
    private final Long packageId = tenantId + 1;

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private TenantService tenantService;
    @Autowired
    private MenuService menuService;
    @Autowired
    private RoleService roleService;

    private Long adminRoleId;
    private Long normalRoleId;
    private final List<Long> extraPackageIds = new ArrayList<>();

    @BeforeEach
    void insertProbeData() {
        insertPackage(packageId, PACKAGE_MENU_IDS);
        jdbcTemplate.update("INSERT INTO tenant (id, name, code, package_id, create_user, "
            + "create_time) VALUES (?, ?, ?, ?, 1, NOW())", tenantId, "qa_tn_" + suffix,
            "qa_tc_" + suffix, packageId);
        adminRoleId = insertRole("admin", true);
        normalRoleId = insertRole("qa_pkg_" + suffix, false);
        insertRoleMenu(adminRoleId, 1000L);
        insertRoleMenu(adminRoleId, OVER_PACKAGE_MENU_ID);
        insertRoleMenu(normalRoleId, 1000L);
        insertRoleMenu(normalRoleId, OVER_PACKAGE_MENU_ID);
    }

    @AfterEach
    void removeProbeData() {
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE role_id IN (?, ?)", adminRoleId,
            normalRoleId);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id IN (?, ?)", adminRoleId, normalRoleId);
        jdbcTemplate.update("DELETE FROM tenant WHERE id = ?", tenantId);
        jdbcTemplate.update("DELETE FROM tenant_package_menu WHERE package_id = ?", packageId);
        jdbcTemplate.update("DELETE FROM tenant_package WHERE id = ?", packageId);
        extraPackageIds.forEach(id -> {
            jdbcTemplate.update("DELETE FROM tenant_package_menu WHERE package_id = ?", id);
            jdbcTemplate.update("DELETE FROM tenant_package WHERE id = ?", id);
        });
    }

    @Test
    void shouldConvergeAdminRoleAndRejectRealOverPackageMenu() {
        tenantService.cleanupOverPackageRoleMenus(tenantId, PACKAGE_MENU_IDS);

        assertThat(menuIdsOf(adminRoleId)).as("租户管理员角色应重置为套餐菜单")
            .containsExactlyInAnyOrderElementsOf(PACKAGE_MENU_IDS);
        assertThat(menuIdsOf(normalRoleId)).as("非内置角色仅保留套餐内授权")
            .containsExactly(1000L);

        AtomicReference<List<Long>> currentMenuIds = new AtomicReference<>();
        TenantUtils.execute(tenantId,
            () -> currentMenuIds.set(menuService.listCurrentTenantMenuIds()));
        assertThat(currentMenuIds.get()).as("套餐上限不应再包含管理员角色的越界菜单")
            .containsExactlyInAnyOrderElementsOf(PACKAGE_MENU_IDS)
            .doesNotContain(OVER_PACKAGE_MENU_ID);

        RolePermissionUpdateReq req = new RolePermissionUpdateReq();
        req.setMenuIds(List.of(OVER_PACKAGE_MENU_ID));
        assertThatThrownBy(() -> TenantUtils.execute(tenantId,
            () -> roleService.updatePermission(normalRoleId, req)))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("超出当前租户套餐");
    }

    @Test
    void shouldConvergeWhenPackageChangedWithoutRestart() {
        Long newPackageId = packageId + 1;
        List<Long> newMenuIds = List.of(1000L, 1010L);
        insertPackage(newPackageId, newMenuIds);

        tenantService.update(tenantReq(newPackageId), tenantId);

        assertThat(menuIdsOf(adminRoleId)).as("换套餐后租户管理员角色应立即等于新套餐菜单")
            .containsExactlyInAnyOrderElementsOf(newMenuIds);
        assertThat(menuIdsOf(normalRoleId)).as("非内置角色的套餐外菜单授权应立即撤销")
            .containsExactly(1000L);
        assertThat(currentTenantMenuIds()).as("换套餐后服务端菜单上限应立即收缩到新套餐")
            .containsExactlyInAnyOrderElementsOf(newMenuIds)
            .doesNotContain(OVER_PACKAGE_MENU_ID);

        RolePermissionUpdateReq req = new RolePermissionUpdateReq();
        req.setMenuIds(List.of(OVER_PACKAGE_MENU_ID));
        assertThatThrownBy(() -> TenantUtils.execute(tenantId,
            () -> roleService.updatePermission(normalRoleId, req)))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("超出当前租户套餐");
    }

    @Test
    void shouldConvergeWhenNewPackageHasEmptyMenuList() {
        Long emptyPackageId = packageId + 2;
        insertPackage(emptyPackageId, List.of());

        tenantService.update(tenantReq(emptyPackageId), tenantId);

        assertThat(menuIdsOf(adminRoleId)).as("空套餐下租户管理员角色应无菜单").isEmpty();
        assertThat(menuIdsOf(normalRoleId)).as("空套餐下非内置角色授权应全部撤销").isEmpty();
        assertThat(currentTenantMenuIds()).as("空套餐下服务端菜单上限应为空").isEmpty();
    }

    @Test
    void shouldCleanNonSystemRolesWhenNewPackageChangedAndTenantAdminRoleMissing() {
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE role_id = ?", adminRoleId);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id = ?", adminRoleId);
        Long newPackageId = packageId + 3;
        insertPackage(newPackageId, List.of(1000L));

        tenantService.update(tenantReq(newPackageId), tenantId);

        assertThat(menuIdsOf(normalRoleId)).as("无租户管理员角色时仍应撤销非内置角色的套餐外授权")
            .containsExactly(1000L);
        assertThat(currentTenantMenuIds()).as("无租户管理员角色时套餐上限为空，而不是沿用旧授权")
            .isEmpty();
    }

    private TenantReq tenantReq(Long newPackageId) {
        TenantReq req = new TenantReq();
        req.setName("qa_tn_" + suffix);
        req.setDomain("qa_tc_" + suffix);
        req.setExpireTime(LocalDateTime.now().plusDays(30));
        req.setPackageId(newPackageId);
        return req;
    }

    private List<Long> currentTenantMenuIds() {
        AtomicReference<List<Long>> currentMenuIds = new AtomicReference<>();
        TenantUtils.execute(tenantId,
            () -> currentMenuIds.set(menuService.listCurrentTenantMenuIds()));
        return currentMenuIds.get();
    }

    private void insertPackage(Long id, List<Long> menuIds) {
        jdbcTemplate.update("INSERT INTO tenant_package (id, name, create_user, create_time) "
            + "VALUES (?, ?, 1, NOW())", id, "qa_pkg_" + id);
        menuIds.forEach(menuId -> jdbcTemplate.update(
            "INSERT INTO tenant_package_menu (package_id, menu_id) VALUES (?, ?)", id, menuId));
        extraPackageIds.add(id);
    }

    private Long insertRole(String code, boolean builtIn) {
        jdbcTemplate.update("INSERT INTO sys_role (name, code, data_scope, sort, is_system, "
            + "create_user, create_time, deleted, tenant_id) VALUES (?, ?, 4, 9, ?, 1, NOW(), 0, ?)",
            (builtIn ? "qa_a_" : "qa_n_") + suffix, code, builtIn, tenantId);
        return jdbcTemplate.queryForObject(
            "SELECT id FROM sys_role WHERE code = ? AND tenant_id = ?", Long.class, code, tenantId);
    }

    private void insertRoleMenu(Long roleId, Long menuId) {
        jdbcTemplate.update("INSERT INTO sys_role_menu (role_id, menu_id, tenant_id) "
            + "VALUES (?, ?, ?)", roleId, menuId, tenantId);
    }

    private List<Long> menuIdsOf(Long roleId) {
        return jdbcTemplate.queryForList(
            "SELECT menu_id FROM sys_role_menu WHERE role_id = ? ORDER BY menu_id", Long.class,
            roleId);
    }
}

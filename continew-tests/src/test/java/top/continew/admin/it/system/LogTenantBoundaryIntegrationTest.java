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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.LogMapper;
import top.continew.admin.system.model.query.LogQuery;
import top.continew.admin.system.model.resp.dashboard.DashboardAccessTrendResp;
import top.continew.admin.system.model.resp.dashboard.DashboardChartCommonResp;
import top.continew.admin.system.model.resp.dashboard.DashboardOverviewCommonResp;
import top.continew.admin.system.model.resp.log.LogDetailResp;
import top.continew.admin.system.model.resp.log.LogResp;
import top.continew.admin.system.model.resp.log.OperationLogExportResp;
import top.continew.admin.system.service.DashboardService;
import top.continew.admin.system.service.LogService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.excel.util.ExcelUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * 系统日志与仪表盘原始 SQL 的租户边界集成测试（L2）
 *
 * <p>
 * sys_log 未在实体声明 tenantId，且 LogMapper.xml 包含 JOIN、标量子查询、GROUP BY 与
 * 注解计数语句，需在真实租户拦截器下验证租户隔离而非仅依赖单元测试。探针日志与用户
 * 使用专用租户及唯一前缀，用例后物理清理。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class LogTenantBoundaryIntegrationTest extends BaseIntegrationTest {

    private static final Long TENANT_A = 991001L;
    private static final Long TENANT_B = 991002L;

    @Autowired
    private LogMapper logMapper;

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private LogService logService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String probePrefix;
    private String probeToken;
    private LocalDateTime probeTime;
    private String moduleA;
    private String moduleB;
    private String osA;
    private String osB;
    private String browserA;
    private String browserB;
    private String addressA;
    private String addressB;
    private String ipA;
    private String ipB;

    @BeforeEach
    void prepareProbeData() {
        probeToken = Long.toString(System.nanoTime(), 36);
        probePrefix = "qa_log_boundary_" + probeToken;
        probeTime = LocalDate.now().atTime(10, 5);
        moduleA = probePrefix + "_module_a";
        moduleB = probePrefix + "_module_b";
        osA = probePrefix + "_os_a";
        osB = probePrefix + "_os_b";
        browserA = probePrefix + "BrowserA 1.0";
        browserB = probePrefix + "BrowserB 2.0";
        addressA = "中国" + probePrefix + "省A";
        addressB = "中国" + probePrefix + "省B";
        int ipThird = Math.floorMod(probePrefix.hashCode(), 200) + 1;
        ipA = "10.99." + ipThird + ".1";
        ipB = "10.99." + ipThird + ".2";
        cleanProbeData();
        CacheUtils.evictAll(CacheConstants.DASHBOARD_KEY_PREFIX + "PV:");
        CacheUtils.evictAll(CacheConstants.DASHBOARD_KEY_PREFIX + "IP:");
    }

    @AfterEach
    void cleanUp() {
        cleanProbeData();
        CacheUtils.evictAll(CacheConstants.DASHBOARD_KEY_PREFIX + "PV:");
        CacheUtils.evictAll(CacheConstants.DASHBOARD_KEY_PREFIX + "IP:");
    }

    private void cleanProbeData() {
        jdbcTemplate.update("DELETE FROM sys_log WHERE description LIKE ?", probePrefix + "%");
        jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE ?", probePrefix + "%");
    }

    @Test
    void rawSqlQueriesShouldNotLeakOtherTenantLogs() {
        insertBaseLogs();

        AtomicReference<Long> countA = new AtomicReference<>();
        AtomicReference<Long> countB = new AtomicReference<>();
        TenantUtils.execute(TENANT_A, () -> countA.set(logMapper.selectTotalCount()));
        TenantUtils.execute(TENANT_B, () -> countB.set(logMapper.selectTotalCount()));
        assertThat(countA.get()).as("selectTotalCount 只应统计当前租户").isEqualTo(2L);
        assertThat(countB.get()).as("selectTotalCount 只应统计当前租户").isEqualTo(2L);

        List<LogResp> pageA = queryPage(TENANT_A);
        List<LogResp> pageB = queryPage(TENANT_B);
        assertThat(pageA).as("分页 JOIN 查询只应返回当前租户日志").extracting(LogResp::getDescription)
            .anyMatch(desc -> desc.startsWith(probePrefix + "_a"))
            .noneMatch(desc -> desc.startsWith(probePrefix + "_b"));
        assertThat(pageB).extracting(LogResp::getDescription)
            .anyMatch(desc -> desc.startsWith(probePrefix + "_b"))
            .noneMatch(desc -> desc.startsWith(probePrefix + "_a"));

        List<LogResp> listA = queryList(TENANT_A);
        List<LogResp> listB = queryList(TENANT_B);
        assertThat(listA).extracting(LogResp::getDescription)
            .anyMatch(desc -> desc.startsWith(probePrefix + "_a"))
            .noneMatch(desc -> desc.startsWith(probePrefix + "_b"));
        assertThat(listB).extracting(LogResp::getDescription)
            .anyMatch(desc -> desc.startsWith(probePrefix + "_b"))
            .noneMatch(desc -> desc.startsWith(probePrefix + "_a"));

    }

    @Test
    void dashboardRawSqlQueriesShouldNotLeakOtherTenantLogs() {
        insertBaseLogs();

        DashboardOverviewCommonResp pvA = query(TENANT_A, logMapper::selectDashboardOverviewPv);
        DashboardOverviewCommonResp pvB = query(TENANT_B, logMapper::selectDashboardOverviewPv);
        assertThat(pvA.getTotal()).as("PV 总览标量子查询只应统计当前租户").isEqualTo(2L);
        assertThat(pvB.getTotal()).as("PV 总览标量子查询只应统计当前租户").isEqualTo(2L);
        assertThat(pvA.getToday()).isEqualTo(2L);
        assertThat(pvB.getToday()).isEqualTo(2L);

        DashboardOverviewCommonResp ipOverviewA = query(TENANT_A,
            logMapper::selectDashboardOverviewIp);
        DashboardOverviewCommonResp ipOverviewB = query(TENANT_B,
            logMapper::selectDashboardOverviewIp);
        assertThat(ipOverviewA.getTotal()).as("IP 总览标量子查询只应统计当前租户").isEqualTo(1L);
        assertThat(ipOverviewB.getTotal()).as("IP 总览标量子查询只应统计当前租户").isEqualTo(1L);

        String month = DateTimeFormatter.ofPattern("yyyy-MM").format(probeTime);
        List<DashboardChartCommonResp> monthlyPvA = query(TENANT_A,
            () -> logMapper.selectListDashboardAnalysisPv(List.of(month)));
        List<DashboardChartCommonResp> monthlyIpA = query(TENANT_A,
            () -> logMapper.selectListDashboardAnalysisIp(List.of(month)));
        assertThat(valueOf(monthlyPvA, month)).as("按月 PV GROUP BY 只应统计当前租户").isEqualTo(2L);
        assertThat(valueOf(monthlyIpA, month)).as("按月 IP GROUP BY 只应统计当前租户").isEqualTo(1L);

        List<DashboardChartCommonResp> modulesA = query(TENANT_A,
            () -> logMapper.selectListDashboardAnalysisModule(1000));
        assertThat(valueOf(modulesA, moduleA)).isEqualTo(2L);
        assertThat(valueOf(modulesA, moduleB)).isNull();

        List<DashboardChartCommonResp> osListA = query(TENANT_A,
            () -> logMapper.selectListDashboardAnalysisOs(1000));
        assertThat(valueOf(osListA, osA)).isEqualTo(2L);
        assertThat(valueOf(osListA, osB)).isNull();

        List<DashboardChartCommonResp> browserListA = query(TENANT_A,
            () -> logMapper.selectListDashboardAnalysisBrowser(1000));
        assertThat(valueOf(browserListA, probePrefix + "BrowserA")).isEqualTo(2L);
        assertThat(valueOf(browserListA, probePrefix + "BrowserB")).isNull();

        List<DashboardChartCommonResp> geoA = query(TENANT_A,
            logMapper::selectListDashboardAnalysisGeo);
        assertThat(valueOf(geoA, addressA)).isEqualTo(2L);
        assertThat(valueOf(geoA, addressB)).isNull();

        List<DashboardChartCommonResp> timeslotA = query(TENANT_A,
            logMapper::selectListDashboardAnalysisTimeslot);
        assertThat(valueOf(timeslotA, "10:00")).as("访问时段 GROUP BY 只应统计当前租户").isEqualTo(2L);

        LocalDateTime start = probeTime.toLocalDate().atStartOfDay();
        LocalDateTime end = start.plusDays(1);
        List<DashboardAccessTrendResp> trendA = query(TENANT_A,
            () -> logMapper.selectListDashboardAccessTrend(start, end));
        DashboardAccessTrendResp todayA = trendA.stream()
            .filter(item -> probeTime.toLocalDate().toString().equals(item.getDate()))
            .findFirst()
            .orElse(null);
        assertThat(todayA).as("访问趋势查询应返回今日租户 A 数据").isNotNull();
        assertThat(todayA.getPvCount()).isEqualTo(2L);
        assertThat(todayA.getIpCount()).isEqualTo(1L);
    }

    @Test
    void logJoinShouldNotLeakOtherTenantUserNickname() {
        long userBId = insertUser(TENANT_B, "user_b");
        long userAId = insertUser(TENANT_A, "user_a");
        insertLog(TENANT_A, "a_join", moduleA, osA, browserA, addressA, ipA, userAId);
        insertLog(TENANT_A, "a_forged_user", moduleA, osA, browserA, addressA, ipA, userBId);

        List<LogResp> pageA = queryPage(TENANT_A);
        assertThat(pageA).filteredOn(row -> row.getDescription()
            .startsWith(probePrefix + "_a_join")).singleElement().satisfies(row -> {
                assertThat(row.getCreateUserString()).as("同租户操作人昵称应正常关联")
                    .isEqualTo("nick_user_a_" + probeToken);
            });
        assertThat(pageA).filteredOn(row -> row.getDescription()
            .startsWith(probePrefix + "_a_forged_user")).allSatisfy(
                row -> assertThat(row
                    .getCreateUserString()).as("JOIN 不得泄露其他租户用户昵称").isNull());
    }

    @Test
    void dashboardServiceShouldIsolateTenantAndRejectCrossTenantDetail() {
        insertLog(TENANT_A, "svc_a", moduleA, osA, browserA, addressA, ipA, null);
        insertLog(TENANT_B, "svc_b", moduleB, osB, browserB, addressB, ipB, null);
        Long logIdA = queryLogId("svc_a");
        Long logIdB = queryLogId("svc_b");

        AtomicReference<DashboardOverviewCommonResp> overviewA = new AtomicReference<>();
        AtomicReference<DashboardOverviewCommonResp> overviewB = new AtomicReference<>();
        TenantUtils.execute(TENANT_A, () -> overviewA.set(dashboardService.getOverviewPv()));
        TenantUtils.execute(TENANT_B, () -> overviewB.set(dashboardService.getOverviewPv()));
        assertThat(overviewA.get().getTotal()).isEqualTo(1L);
        assertThat(overviewB.get().getTotal()).isEqualTo(1L);

        assertThatThrownBy(() -> TenantUtils.execute(TENANT_B, () -> logService.get(logIdA)))
            .as("跨租户读取日志详情应拒绝").hasMessageContaining("不存在");
        assertThatThrownBy(() -> TenantUtils.execute(TENANT_A, () -> logService.get(logIdB)))
            .as("跨租户读取日志详情应拒绝").hasMessageContaining("不存在");
        LogDetailResp ownDetail = query(TENANT_A, () -> logService.get(logIdA));
        assertThat(ownDetail.getDescription()).isEqualTo(probePrefix + "_svc_a");
    }

    @Test
    void logExportShouldOnlyIncludeCurrentTenantRows() {
        insertLog(TENANT_A, "export_a", moduleA, osA, browserA, addressA, ipA, null);
        insertLog(TENANT_B, "export_b", moduleB, osB, browserB, addressB, ipB, null);
        try (MockedStatic<ExcelUtils> excelUtils = mockStatic(ExcelUtils.class)) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            TenantUtils.execute(TENANT_A, () -> logService.exportOperationLog(new LogQuery(),
                new SortQuery(), response));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<OperationLogExportResp>> captor =
                ArgumentCaptor.forClass((Class) List.class);
            excelUtils.verify(() -> ExcelUtils.export(captor.capture(), eq("导出操作日志数据"),
                eq(OperationLogExportResp.class), any(HttpServletResponse.class)));
            List<String> descriptions = captor.getValue().stream()
                .map(OperationLogExportResp::getDescription)
                .filter(desc -> desc.startsWith(probePrefix))
                .toList();
            assertThat(descriptions).containsExactly(probePrefix + "_export_a");
        }
    }

    @Test
    void dashboardCacheShouldNotMixTenants() {
        LocalDateTime previousMonth = YearMonth.now().minusMonths(1).atDay(15).atTime(9, 0);
        insertLog(TENANT_A, "cache_a", moduleA, osA, browserA, addressA, ipA, null);
        insertLogAt(TENANT_A, "cache_a_prev", moduleA, osA, browserA, addressA, ipA, null,
            previousMonth);
        insertLog(TENANT_B, "cache_b", moduleB, osB, browserB, addressB, ipB, null);
        insertLogAt(TENANT_B, "cache_b_prev1", moduleB, osB, browserB, addressB, ipB, null,
            previousMonth);
        insertLogAt(TENANT_B, "cache_b_prev2", moduleB, osB, browserB, addressB, ipB, null,
            previousMonth);

        DashboardOverviewCommonResp overviewA = query(TENANT_A,
            () -> dashboardService.getOverviewPv());
        DashboardOverviewCommonResp overviewB = query(TENANT_B,
            () -> dashboardService.getOverviewPv());
        assertThat(overviewA.getTotal()).isEqualTo(2L);
        assertThat(overviewB.getTotal()).isEqualTo(3L);
        String previousMonthKey = DateTimeFormatter.ofPattern("yyyy-MM").format(previousMonth);
        assertThat(valueOf(overviewA.getDataList(), previousMonthKey)).isEqualTo(1L);
        assertThat(valueOf(overviewB.getDataList(), previousMonthKey)).isEqualTo(2L);
    }

    private void insertBaseLogs() {
        insertLog(TENANT_A, "a1", moduleA, osA, browserA, addressA, ipA, null);
        insertLog(TENANT_A, "a2", moduleA, osA, browserA, addressA, ipA, null);
        insertLog(TENANT_B, "b1", moduleB, osB, browserB, addressB, ipB, null);
        insertLog(TENANT_B, "b2", moduleB, osB, browserB, addressB, ipB, null);
    }

    private List<LogResp> queryPage(Long tenantId) {
        return query(tenantId,
            () -> logMapper.selectLogPage(new Page<>(1, 1000), new QueryWrapper<>()).getRecords());
    }

    private List<LogResp> queryList(Long tenantId) {
        return query(tenantId, () -> logMapper.selectLogList(new QueryWrapper<>()));
    }

    private Long queryLogId(String suffix) {
        return jdbcTemplate.queryForObject("SELECT id FROM sys_log WHERE description = ?",
            Long.class, probePrefix + "_" + suffix);
    }

    private <T> T query(Long tenantId, Supplier<T> supplier) {
        AtomicReference<T> reference = new AtomicReference<>();
        TenantUtils.execute(tenantId, () -> reference.set(supplier.get()));
        return reference.get();
    }

    private static Long valueOf(List<DashboardChartCommonResp> list, String name) {
        return list.stream()
            .filter(item -> name.equals(item.getName()))
            .map(DashboardChartCommonResp::getValue)
            .findFirst()
            .orElse(null);
    }

    private void insertLog(Long tenantId, String suffix, String module, String os, String browser,
        String address, String ip, Long createUser) {
        insertLogAt(tenantId, suffix, module, os, browser, address, ip, createUser, probeTime);
    }

    private void insertLogAt(Long tenantId, String suffix, String module, String os, String browser,
        String address, String ip, Long createUser, LocalDateTime createTime) {
        jdbcTemplate.update(
            "INSERT INTO sys_log (description, module, request_url, request_method, "
                + "status_code, time_taken, status, ip, address, browser, os, create_user, create_time, "
                + "tenant_id) VALUES (?, ?, '/system/qa', 'GET', 200, 10, 1, ?, ?, ?, ?, ?, ?, ?)",
            probePrefix + "_" + suffix, module, ip, address, browser, os, createUser, createTime,
            tenantId);
    }

    private long insertUser(Long tenantId, String suffix) {
        String username = probePrefix + "_" + suffix;
        jdbcTemplate.update("INSERT INTO sys_user (username, nickname, gender, status, is_system, "
            + "dept_id, create_time, deleted, tenant_id) VALUES (?, ?, 0, 1, b'0', 1, NOW(), 0, ?)",
            username, "nick_" + suffix + "_" + probeToken, tenantId);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE username = ?", Long.class,
            username);
    }
}

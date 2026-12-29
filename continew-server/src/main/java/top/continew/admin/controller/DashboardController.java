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

package top.continew.admin.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.resp.dashboard.DashboardAccessTrendResp;
import top.continew.admin.system.model.resp.dashboard.DashboardChartCommonResp;
import top.continew.admin.system.model.resp.dashboard.DashboardNoticeResp;
import top.continew.admin.system.model.resp.dashboard.DashboardOverviewCommonResp;
import top.continew.admin.system.service.DashboardService;
import top.continew.starter.log.annotation.Log;

import java.io.IOException;
import java.util.List;

/**
 * 仪表盘 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "仪表盘 API")
@Log(ignore = true)
@RestController
@RequiredArgsConstructor
@RequestMapping("/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    /**
     * 查询仪表盘公告列表。
     *
     * @return 仪表盘公告列表
     */
    @Operation(summary = "查询公告列表", description = "查询公告列表")
    @GetMapping("/notice")
    public List<DashboardNoticeResp> listNotice() {
        return dashboardService.listNotice();
    }

    @Operation(summary = "查询PV总览", description = "查询PV总览")
    @GetMapping("/analysis/overview/pv")
    public DashboardOverviewCommonResp getOverviewPv() {
        return dashboardService.getOverviewPv();
    }

    @Operation(summary = "查询IP总览", description = "查询IP总览")
    @GetMapping("/analysis/overview/ip")
    public DashboardOverviewCommonResp getOverviewIp() {
        return dashboardService.getOverviewIp();
    }

    @Operation(summary = "查询地域分析", description = "查询地域分析")
    @GetMapping("/analysis/geo")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "GEO", key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId()",
        sync = true)
    public List<DashboardChartCommonResp> getAnalysisGeo() throws IOException {
        return dashboardService.getAnalysisGeo();
    }

    /**
     * 查询近 7 天或 30 天的访问趋势，其他天数直接拒绝。
     *
     * @param days 统计天数
     * @return 访问趋势列表
     */
    @Operation(summary = "查询访问趋势信息", description = "查询访问趋势信息")
    @Parameter(name = "days", description = "日期数", example = "30", in = ParameterIn.PATH)
    @GetMapping("/access/trend/{days}")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "ACCESS_TREND",
        key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId() + ':' + #days",
        sync = true)
    public List<DashboardAccessTrendResp> listAccessTrend(@PathVariable Integer days) {
        AdminMessages.reject(7 != days && 30 != days, "system.dashboard.trendRange");
        return dashboardService.listAccessTrend(days);
    }

    @Operation(summary = "查询访问时段分析", description = "查询访问时段分析")
    @GetMapping("/analysis/timeslot")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "TIMESLOT", key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId()",
        sync = true)
    public List<DashboardChartCommonResp> getAnalysisTimeslot() {
        return dashboardService.getAnalysisTimeslot();
    }

    @Operation(summary = "查询模块分析", description = "查询模块分析")
    @GetMapping("/analysis/module")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "MODULE", key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId()",
        sync = true)
    public List<DashboardChartCommonResp> getAnalysisModule() {
        return dashboardService.getAnalysisModule();
    }

    @Operation(summary = "查询终端分析", description = "查询终端分析")
    @GetMapping("/analysis/os")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "OS", key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId()",
        sync = true)
    public List<DashboardChartCommonResp> getAnalysisOs() {
        return dashboardService.getAnalysisOs();
    }

    @Operation(summary = "查询浏览器分析", description = "查询浏览器分析")
    @GetMapping("/analysis/browser")
    @Cacheable(cacheNames = CacheConstants.DASHBOARD_KEY_PREFIX
        + "BROWSER", key = "T(top.continew.admin.common.util.TenantCacheUtils).currentTenantId()",
        sync = true)
    public List<DashboardChartCommonResp> getAnalysisBrowser() {
        return dashboardService.getAnalysisBrowser();
    }
}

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

package top.continew.admin.system.controller;

import cn.dev33.satoken.annotation.SaCheckPermission;
import cn.dev33.satoken.annotation.SaMode;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.security.PlatformIdentityGuard;
import top.continew.admin.system.enums.OptionCategoryEnum;
import top.continew.admin.system.model.query.OptionQuery;
import top.continew.admin.system.model.req.OptionReq;
import top.continew.admin.system.model.req.OptionValueResetReq;
import top.continew.admin.system.model.resp.OptionResp;
import top.continew.admin.system.service.OptionService;

import jakarta.validation.Valid;
import java.util.Arrays;
import java.util.List;

/**
 * 参数管理 API
 *
 * @author Bull-BCLS
 * @since 1.2.0
 */
@Tag(name = "参数管理 API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/system/option")
public class OptionController {

    private final OptionService baseService;

    /**
     * 查询参数列表
     *
     * @param query 查询条件
     * @return 参数列表
     */
    @Operation(summary = "查询参数列表", description = "查询参数列表")
    @SaCheckPermission(
        value = {"system:siteConfig:get", "system:securityConfig:get", "system:loginConfig:get",
            "system:mailConfig:get"},
        mode = SaMode.OR)
    @GetMapping
    public List<OptionResp> list(@Valid OptionQuery query) {
        PlatformIdentityGuard.requirePlatformAccount();
        List<OptionCategoryEnum> allowedCategories = Arrays.stream(OptionCategoryEnum.values())
            .filter(category -> StpUtil.hasPermission(category.getPermission("get")))
            .toList();
        if (StrUtil.isNotBlank(query.getCategory())) {
            OptionCategoryEnum requested = Arrays.stream(OptionCategoryEnum.values())
                .filter(category -> category.name().equals(query.getCategory()))
                .findFirst()
                .orElse(null);
            AdminMessages.reject(requested == null, "system.option.categoryInvalid",
                query.getCategory());
            if (!allowedCategories.contains(requested)) {
                StpUtil.checkPermission(requested.getPermission("get"));
            }
        }
        return baseService.list(query)
            .stream()
            .filter(option -> allowedCategories.stream()
                .anyMatch(category -> category.name().equals(option.getCategory())))
            .toList();
    }

    /**
     * 更新选项配置。
     *
     * @param options 选项模式列表
     */
    @Operation(summary = "修改参数", description = "修改参数")
    @SaCheckPermission(value = {"system:siteConfig:update", "system:securityConfig:update",
        "system:loginConfig:update",
        "system:mailConfig:update"}, mode = SaMode.OR)
    @PutMapping
    public void update(@RequestBody @Valid List<OptionReq> options) {
        PlatformIdentityGuard.requirePlatformAccount();
        baseService.update(options);
    }

    /**
     * 重置指定选项的值。
     *
     * @param req 选项重置请求
     */
    @Operation(summary = "重置参数", description = "重置参数")
    @SaCheckPermission(value = {"system:siteConfig:update", "system:securityConfig:update",
        "system:loginConfig:update",
        "system:mailConfig:update"}, mode = SaMode.OR)
    @PatchMapping("/value")
    public void resetValue(@RequestBody @Valid OptionValueResetReq req) {
        PlatformIdentityGuard.requirePlatformAccount();
        baseService.resetValue(req);
    }
}

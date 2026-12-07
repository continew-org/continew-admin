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

package top.continew.admin.tenant.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.tenant.model.entity.TenantDO;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.TenantService;
import top.continew.starter.extension.tenant.annotation.ConditionalOnEnabledTenant;

import java.util.List;
import java.util.Objects;

/**
 * 历史超套餐菜单授权清理
 *
 * <p>启动时对已配置套餐的非默认租户做一次幂等收缩：先将租户管理员角色收敛至套餐菜单，再清理
 * 非内置角色超出套餐范围的菜单授权，并强制相关会话失效。放在应用侧而非变更集，是因为 SQL 删除
 * 后无法反查受影响的角色与在线会话。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@ConditionalOnEnabledTenant
@Slf4j
@RequiredArgsConstructor
public class TenantPackageMenuHistoryCleaner implements ApplicationRunner {

    private final TenantService tenantService;
    private final PackageMenuService packageMenuService;
    private final TenantExtensionProperties tenantExtensionProperties;

    @Override
    public void run(ApplicationArguments args) {
        Long defaultTenantId = tenantExtensionProperties.getDefaultTenantId();
        List<TenantDO> tenants = tenantService.list();
        tenants.stream()
            .filter(tenant -> tenant.getPackageId() != null)
            .filter(tenant -> !Objects.equals(tenant.getId(), defaultTenantId))
            .forEach(tenant -> {
                try {
                    List<Long> packageMenuIds =
                        packageMenuService.listMenuIdsByPackageId(tenant.getPackageId());
                    tenantService.cleanupOverPackageRoleMenus(tenant.getId(), packageMenuIds);
                } catch (RuntimeException e) {
                    // 单个租户数据异常不能阻断其余租户的收敛，更不能让应用启动失败
                    log.warn("租户 [{}] 历史超套餐菜单清理失败，已跳过", tenant.getId(), e);
                }
            });
    }
}

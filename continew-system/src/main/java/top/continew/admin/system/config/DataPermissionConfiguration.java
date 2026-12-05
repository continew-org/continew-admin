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

package top.continew.admin.system.config;

import com.baomidou.mybatisplus.extension.plugins.handler.DataPermissionHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

/**
 * 数据权限配置
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Configuration
@RequiredArgsConstructor
public class DataPermissionConfiguration {

    private final DataPermissionUserDataProvider userDataProvider;
    private final DataResourceService dataResourceService;
    private final DataRuleService dataRuleService;
    private final DataRuleSqlBuilder dataRuleSqlBuilder;

    /**
     * 数据权限处理器
     *
     * @return 数据权限处理器
     */
    @Bean
    public DataPermissionHandler dataPermissionHandler() {
        return new AdminDataPermissionHandler(userDataProvider, dataResourceService,
            dataRuleService, dataRuleSqlBuilder);
    }
}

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
import org.springframework.context.annotation.Lazy;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

import javax.sql.DataSource;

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

    /**
     * 数据权限处理器
     *
     * <p>数据服务以懒加载代理注入：处理器直接依赖它们会让 Mapper 层与 SQL 会话工厂形成启动期
     * 循环依赖，导致数据权限拦截器来不及加入 MyBatis-Plus 拦截链。</p>
     *
     * @param dataSource          数据源
     * @param dataResourceService 数据资源服务
     * @param dataRuleService     数据规则服务
     * @param dataRuleSqlBuilder  数据规则 SQL 构建器
     * @return 数据权限处理器
     */
    @Bean
    public DataPermissionHandler dataPermissionHandler(
        DataSource dataSource,
        @Lazy DataResourceService dataResourceService,
        @Lazy DataRuleService dataRuleService,
        @Lazy DataRuleSqlBuilder dataRuleSqlBuilder) {
        return new AdminDataPermissionHandler(userDataProvider, dataSource,
            dataResourceService, dataRuleService, dataRuleSqlBuilder);
    }
}

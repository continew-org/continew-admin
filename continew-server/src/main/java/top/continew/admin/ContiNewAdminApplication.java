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

package top.continew.admin;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.net.NetUtil;
import cn.hutool.core.util.URLUtil;
import cn.hutool.extra.spring.SpringUtil;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.SpringBootVersion;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.server.autoconfigure.ServerProperties;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.starter.core.ContiNewStarterVersion;
import top.continew.starter.core.autoconfigure.application.ApplicationProperties;
import top.continew.starter.extension.crud.annotation.EnableCrudApi;
import top.continew.starter.web.annotation.EnableGlobalResponse;
import top.continew.starter.web.model.R;
import top.nextdoc4j.core.configuration.NextDoc4jProperties;

import jakarta.servlet.http.HttpServletResponse;
import java.util.UUID;

/**
 * 启动程序
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Slf4j
@EnableCrudApi
@RestController
@SpringBootApplication
@RequiredArgsConstructor
@EnableScheduling
@EnableAsync(proxyTargetClass = true)
@EnableGlobalResponse
@EnableFeignClients
@MapperScan(basePackages = {"top.continew.admin.**.mapper"})
public class ContiNewAdminApplication implements ApplicationRunner {

    private static final String INSTANCE_ID = UUID.randomUUID().toString();

    private final ApplicationProperties applicationProperties;
    private final ServerProperties serverProperties;

    public static void main(String[] args) {
        SpringApplication application = new SpringApplication(ContiNewAdminApplication.class);
        application.setDefaultProperties(
            MapUtil.of("continew-starter.version", ContiNewStarterVersion.VERSION));
        application.run(args);
    }

    /**
     * 应用信息
     *
     * @param response 响应对象
     * @return 应用信息
     */
    @Hidden
    @SaIgnore
    @GetMapping("/")
    public R index(HttpServletResponse response) {
        response.setHeader("X-Instance-Id", INSTANCE_ID);
        return R.ok(applicationProperties);
    }

    @Override
    public void run(ApplicationArguments args) {
        String hostAddress = NetUtil.getLocalhostStr();
        Integer port = serverProperties.getPort();
        String contextPath = serverProperties.getServlet().getContextPath();
        String baseUrl = URLUtil.normalize("%s:%s%s".formatted(hostAddress, port, contextPath));
        log.info("--------------------------------------------------------");
        log.info("{} server started successfully.", applicationProperties.getName());
        log.info("ContiNew Starter: v{} (Spring Boot: v{})", ContiNewStarterVersion.VERSION,
            SpringBootVersion
                .getVersion());
        log.info("当前版本: v{} (Profile: {})", applicationProperties.getVersion(), SpringUtil
            .getProperty("spring.profiles.active"));
        log.info("服务地址: {}", baseUrl);
        NextDoc4jProperties docProperties = SpringUtil.getBean(NextDoc4jProperties.class);
        if (!docProperties.isProduction()) {
            log.info("接口文档: {}/doc.html", baseUrl);
        }
        log.info("正式开发: https://continew.top/docs/admin/5.x/guide/first-feature");
        log.info("常见问题: https://continew.top/docs/admin/5.x/reference/faq");
        log.info("问题反馈: https://github.com/continew-org/continew-admin/issues");
        log.info("ContiNew Admin: 持续迭代优化的，高质量多租户中后台管理系统框架");
        log.info("AI 编程纪元，从 ContiNew & AI Native Coding 开始优雅编码");
        log.info("--------------------------------------------------------");
    }
}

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

package top.continew.admin.schedule.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import feign.Client;
import feign.Request;
import feign.RequestInterceptor;
import feign.RequestTemplate;
import feign.Response;
import feign.codec.Decoder;
import feign.codec.Encoder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.cloud.openfeign.FeignAutoConfiguration;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.MapPropertySource;
import org.springframework.stereotype.Component;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.bind.annotation.GetMapping;
import top.continew.admin.schedule.api.JobApi;
import top.continew.admin.schedule.api.JobBatchApi;
import top.continew.admin.schedule.api.JobClient;
import top.continew.admin.schedule.api.JobGroupApi;
import top.continew.admin.schedule.constant.JobConstants;
import top.continew.admin.schedule.model.query.JobQuery;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Feign 请求拦截器测试。
 *
 * <p>验证 apply 后请求头携带命名空间与认证令牌两个头部（键与值均断言），
 * 令牌取自调度客户端的实时获取；同时验证拦截器未注册为全局组件，仅对显式声明
 * configuration 的调度 FeignClient 生效。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class FeignRequestInterceptorTest {

    private static final String NAMESPACE = "test-namespace";
    private static final String TOKEN = "unit-test-token";

    private JobClient jobClient;
    private FeignRequestInterceptor interceptor;

    @BeforeEach
    void setUp() {
        jobClient = mock(JobClient.class);
        interceptor = new FeignRequestInterceptor(jobClient);
        ReflectionTestUtils.setField(interceptor, "namespace", NAMESPACE);
    }

    @Test
    void shouldApplyNamespaceHeader() {
        when(jobClient.getToken()).thenReturn(TOKEN);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertEquals(NAMESPACE, template.headers().get(JobConstants.NAMESPACE_ID_HEADER).iterator()
            .next());
        verify(jobClient).getToken();
    }

    @Test
    void shouldApplyAuthTokenHeaderFromJobClient() {
        when(jobClient.getToken()).thenReturn(TOKEN);
        RequestTemplate template = new RequestTemplate();

        interceptor.apply(template);

        assertEquals(TOKEN,
            template.headers().get(JobConstants.AUTH_TOKEN_HEADER).iterator().next());
        verify(jobClient).getToken();
    }

    @Test
    void shouldNotBeRegisteredByComponentScan() {
        assertFalse(
            AnnotatedElementUtils.hasAnnotation(FeignRequestInterceptor.class, Component.class));

        ClassPathScanningCandidateComponentProvider scanner =
            new ClassPathScanningCandidateComponentProvider(true);
        boolean found = scanner
            .findCandidateComponents(FeignRequestInterceptor.class.getPackageName())
            .stream()
            .anyMatch(bd -> FeignRequestInterceptor.class.getName().equals(bd.getBeanClassName()));
        assertFalse(found);
    }

    @Test
    void shouldBeDeclaredInScheduleFeignClientConfigurations() {
        for (Class<?> clientType : List.of(JobApi.class, JobBatchApi.class, JobGroupApi.class)) {
            FeignClient feignClient = clientType.getAnnotation(FeignClient.class);
            assertTrue(
                Arrays.asList(feignClient.configuration()).contains(FeignRequestInterceptor.class));
        }
    }

    @Test
    void shouldOnlyInterceptScheduleFeignClientsInOpenFeignContext() {
        List<Request> capturedRequests = new ArrayList<>();
        Client mockHttpClient = (request, options) -> {
            capturedRequests.add(request);
            return Response.builder()
                .status(200)
                .reason("OK")
                .request(request)
                .headers(Collections.emptyMap())
                .body("{}", StandardCharsets.UTF_8)
                .build();
        };
        JobClient mockJobClient = mock(JobClient.class);
        when(mockJobClient.getToken()).thenReturn(TOKEN);

        try (
            AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("test", Map.of(
                    "snail-job.server.api.url", "http://localhost:8080/snail-job",
                    "snail-job.namespace", NAMESPACE)));
            context.registerBean(JobClient.class, () -> mockJobClient);
            context.registerBean(Client.class, () -> mockHttpClient);
            context.register(FeignAutoConfiguration.class, TestFeignConfig.class);
            context.refresh();

            assertTrue(context.getBeansOfType(RequestInterceptor.class).isEmpty());

            OtherFeignClient otherClient = context.getBean(OtherFeignClient.class);
            otherClient.ping();
            assertEquals(1, capturedRequests.size());
            Request otherRequest = capturedRequests.get(0);
            assertNull(otherRequest.headers().get(JobConstants.NAMESPACE_ID_HEADER));
            assertNull(otherRequest.headers().get(JobConstants.AUTH_TOKEN_HEADER));
            verify(mockJobClient, never()).getToken();

            JobApi jobApi = context.getBean(JobApi.class);
            jobApi.page(new JobQuery());
            assertEquals(2, capturedRequests.size());
            Request jobRequest = capturedRequests.get(1);
            assertEquals(List.of(NAMESPACE),
                List.copyOf(jobRequest.headers().get(JobConstants.NAMESPACE_ID_HEADER)));
            assertEquals(List.of(TOKEN),
                List.copyOf(jobRequest.headers().get(JobConstants.AUTH_TOKEN_HEADER)));
            verify(mockJobClient).getToken();
        }
    }

    @Configuration(proxyBeanMethods = false)
    @EnableFeignClients(clients = {JobApi.class, OtherFeignClient.class})
    static class TestFeignConfig {

        @Bean
        Decoder feignDecoder() {
            return (response, type) -> null;
        }

        @Bean
        Encoder feignEncoder() {
            return (object, bodyType, template) -> {
            };
        }
    }

    @FeignClient(name = "other-client", url = "http://localhost:9999")
    interface OtherFeignClient {

        @GetMapping("/ping")
        String ping();
    }
}

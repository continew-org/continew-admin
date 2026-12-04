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

package top.continew.admin.config.i18n;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import cn.hutool.core.util.ClassUtil;
import cn.hutool.core.util.StrUtil;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.MessageSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.context.MessageSourceProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.beanvalidation.SpringValidatorAdapter;
import tools.jackson.databind.json.JsonMapper;
import top.continew.admin.auth.LoginHandlerFactory;
import top.continew.admin.auth.controller.AuthController;
import top.continew.admin.auth.service.impl.AuthServiceImpl;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.config.exception.AdminGlobalExceptionHandler;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.schedule.model.query.JobPageQuery;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.req.DictItemReq;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.service.ClientService;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserService;
import top.continew.admin.system.service.impl.DictItemServiceImpl;
import top.continew.starter.auth.justauth.AuthRequestFactory;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.core.autoconfigure.application.ApplicationProperties;
import top.continew.starter.core.enums.BaseEnum;
import top.continew.starter.extension.crud.autoconfigure.CrudProperties;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;
import top.continew.starter.validation.autoconfigure.ValidationAutoConfiguration;
import top.continew.starter.web.autoconfigure.response.GlobalResponseBodyAdvice;
import top.continew.starter.web.autoconfigure.response.GlobalResponseProperties;
import top.continew.starter.web.model.DefaultGlobalResponseFactory;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 生产消息源与校验器的双语资源契约
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AdminMessageBundleTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");
    private final ApplicationContextRunner runner = new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(AutoConfigurations.of(MessageSourceAutoConfiguration.class))
        .withUserConfiguration(ValidationAutoConfiguration.class);

    @Test
    void everyConfiguredBundleHasMatchingKeysAndPlaceholdersWithoutShadowing() {
        runner.run(ctx -> {
            Set<String> seen = new HashSet<>();
            for (String basename : ctx.getBean(MessageSourceProperties.class).getBasename()) {
                Properties chinese = load(basename + ".properties");
                Properties english = load(basename + "_en_US.properties");
                assertThat(english.stringPropertyNames()).as(basename)
                    .isEqualTo(chinese.stringPropertyNames());
                for (String key : chinese.stringPropertyNames()) {
                    assertThat(seen.add(key)).as("shadowed key: %s", key).isTrue();
                    String zh = chinese.getProperty(key);
                    String en = english.getProperty(key);
                    assertThat(zh).as(key).isNotBlank();
                    assertThat(en).as(key).isNotBlank();
                    assertThat(placeholders(en)).as(key).isEqualTo(placeholders(zh));
                }
            }
        });
    }

    @Test
    void everyRegisteredEnumHasBothLabelsIncludingOptionalPlugins() {
        runner.run(ctx -> {
            Properties chinese = load("i18n/business.properties");
            Properties english = load("i18n/business_en_US.properties");
            ApplicationProperties app = new ApplicationProperties();
            app.setBasePackage("top.continew.admin");
            DictItemServiceImpl dicts =
                new DictItemServiceImpl(app, ctx, new TenantExtensionProperties(), mock());
            dicts.init();
            Set<String> checked = new HashSet<>();
            for (Class<?> type : ClassUtil.scanPackageBySuper(app.getBasePackage(),
                BaseEnum.class)) {
                if (!type.isEnum()) {
                    continue;
                }
                String code =
                    StrUtil.toUnderlineCase(type.getSimpleName()).toLowerCase(Locale.ROOT);
                Object[] constants = type.getEnumConstants();
                List<LabelValueResp> en = dicts.listByDictCode(code, Locale.US);
                List<LabelValueResp> zh = dicts.listByDictCode(code, Locale.SIMPLIFIED_CHINESE);
                assertThat(en).hasSameSizeAs(constants);
                assertThat(zh).hasSameSizeAs(constants);
                for (int i = 0; i < constants.length; i++) {
                    BaseEnum<?> item = (BaseEnum<?>) constants[i];
                    String key = "enum." + code + "." + ((Enum<?>) constants[i]).name();
                    assertThat(chinese.getProperty(key)).as(key).isEqualTo(item.getDescription());
                    assertThat(english.getProperty(key)).as(key).isNotBlank()
                        .doesNotMatch(".*\\p{IsHan}.*");
                    assertThat(en.get(i).getLabel()).as(key).isEqualTo(english.getProperty(key));
                    assertThat(zh.get(i).getLabel()).as(key).isEqualTo(item.getDescription());
                    for (LabelValueResp option : List.of(zh.get(i), en.get(i))) {
                        assertThat(option.getValue()).as(key).isEqualTo(item.getValue());
                        assertThat(option.getExtra()).as(key).isEqualTo(item.getColor());
                    }
                    checked.add(key);
                }
            }
            assertThat(checked).contains("enum.job_execute_reason_enum.TASK_FINISHED",
                "enum.storage_type_enum.OSS", "enum.auth_type_enum.ACCOUNT",
                "enum.gender_enum.UNKNOWN");
        });
    }

    @Test
    void validatorInterpolatesSystemAndPluginConstraintsInTheCurrentLocale() {
        runner.run(ctx -> {
            Validator validator = ctx.getBean(Validator.class);
            LocaleContext previous = LocaleContextHolder.getLocaleContext();
            try {
                LocaleContextHolder.setLocale(Locale.US);
                assertThat(validator.validateValue(DeptReq.class, "name", "x".repeat(31)))
                    .extracting(ConstraintViolation::getMessage)
                    .containsExactly("Name must be at most 30 characters.");
                assertThat(validator.validateValue(JobPageQuery.class, "size", 0))
                    .extracting(ConstraintViolation::getMessage)
                    .containsExactly("Page size must be between 1 and 1000.");
                LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
                assertThat(validator.validateValue(JobPageQuery.class, "size", 0))
                    .extracting(ConstraintViolation::getMessage)
                    .containsExactly("每页条数（取值范围 1-1000）");
                assertThat(validator.validateValue(DeptReq.class, "sort", 0))
                    .extracting(ConstraintViolation::getMessage).containsExactly("排序最小值为 1");
            } finally {
                LocaleContextHolder.setLocaleContext(previous);
            }
        });
    }

    @Test
    void optionalEnglishFieldsDistinguishOmissionAndClearBeforeLengthValidation() {
        runner.run(ctx -> {
            Validator validator = ctx.getBean(Validator.class);
            JsonMapper json = new JsonMapper();
            assertThat(json.readValue("{}", MenuReq.class).getTitleEn()).isNull();
            assertThat(json.readValue("{\"titleEn\":null}", MenuReq.class).getTitleEn()).isNull();
            assertThat(json.readValue("{}", DictItemReq.class).getLabelEn()).isNull();
            assertThat(json.readValue("{\"labelEn\":null}", DictItemReq.class).getLabelEn())
                .isNull();
            for (String input : List.of("", "   ", "  " + "a".repeat(100) + "  ",
                "b".repeat(101))) {
                MenuReq menu =
                    json.treeToValue(json.createObjectNode().put("titleEn", input), MenuReq.class);
                DictItemReq item = json.treeToValue(json.createObjectNode().put("labelEn", input),
                    DictItemReq.class);
                assertThat(menu.getTitleEn()).isEqualTo(input.strip());
                assertThat(item.getLabelEn()).isEqualTo(input.strip());
                int violations = input.strip().length() > 100 ? 1 : 0;
                assertThat(validator.validateProperty(menu, "titleEn")).hasSize(violations);
                assertThat(validator.validateProperty(item, "labelEn")).hasSize(violations);
            }
        });
    }

    @Test
    void loginReturnsTranslatedFieldAndParameterizedBusinessFailures() {
        runner.run(ctx -> {
            ClientResp client = new ClientResp();
            client.setStatus(DisEnableStatusEnum.ENABLE);
            client.setAuthType(List.of("ACCOUNT"));
            ClientService clients = mock(ClientService.class);
            when(clients.getByClientId("account-client")).thenReturn(client);
            AuthServiceImpl auth = new AuthServiceImpl(new LoginHandlerFactory(List.of()), clients,
                mock(RoleService.class), mock(MenuService.class), new CrudProperties());
            AuthController controller = new AuthController(auth, mock(UserService.class),
                ctx.getBeanProvider(SessionQueryService.class),
                ctx.getBeanProvider(AuthRequestFactory.class));
            GlobalResponseProperties config = new GlobalResponseProperties();
            config.setI18n(true);
            MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
                .setLocaleResolver(new AdminLocaleResolver())
                .setValidator(new SpringValidatorAdapter(ctx.getBean(Validator.class)))
                .setControllerAdvice(new AdminGlobalExceptionHandler(),
                    new GlobalResponseBodyAdvice(config, new DefaultGlobalResponseFactory(), ctx))
                .build();
            assertLoginError(mvc, "en-US", "invalid", "Email address is not in a valid format.",
                "400");
            assertLoginError(mvc, "en-US", "user@example.invalid",
                "This client is not authorized to use [Email] authentication.",
                "auth.client.typeNotAuthorized");
            assertLoginError(mvc, "zh-CN", "user@example.invalid", "该客户端暂未授权 [邮箱] 认证",
                "auth.client.typeNotAuthorized");
        });
    }

    private static void assertLoginError(MockMvc mvc, String language, String email,
        String expected, String expectedCode) throws Exception {
        mvc.perform(post("/auth/login").header(HttpHeaders.ACCEPT_LANGUAGE, language)
            .contentType(MediaType.APPLICATION_JSON).content("""
                {"authType":"EMAIL","clientId":"account-client","captcha":"000000","email":"%s"}
                """.formatted(email)))
            .andExpect(status().isOk()).andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.code").value(expectedCode))
            .andExpect(jsonPath("$.msg").value(expected))
            .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void explicitConstraintsReferenceBundleKeysAndRealAnnotationAttributes() {
        runner.run(ctx -> {
            Properties messages = new Properties();
            for (String basename : ctx.getBean(MessageSourceProperties.class).getBasename()) {
                messages.putAll(load(basename + ".properties"));
            }
            Set<String> checked = new HashSet<>();
            PathMatchingResourcePatternResolver resolver =
                new PathMatchingResourcePatternResolver();
            CachingMetadataReaderFactory metadata = new CachingMetadataReaderFactory(resolver);
            for (String path : List.of("model/req", "model/query", "controller")) {
                for (Resource file : resolver.getResources("classpath*:top/continew/admin/**/"
                    + path + "/**/*.class")) {
                    String name =
                        metadata.getMetadataReader(file).getClassMetadata().getClassName();
                    Class<?> type = Class.forName(name, false, getClass().getClassLoader());
                    for (Field field : type.getDeclaredFields()) {
                        checkConstraints(field, messages, checked);
                    }
                    for (Method method : type.getDeclaredMethods()) {
                        for (Parameter parameter : method.getParameters()) {
                            checkConstraints(parameter, messages, checked);
                        }
                    }
                }
            }
            assertThat(checked).contains("validation.name.maxLength", "validation.page.size",
                "validation.file.required");
        });
    }

    private static void checkConstraints(AnnotatedElement element, Properties messages,
        Set<String> checked) throws ReflectiveOperationException {
        for (Annotation annotation : element.getDeclaredAnnotations()) {
            Class<? extends Annotation> type = annotation.annotationType();
            if (!type.isAnnotationPresent(Constraint.class)) {
                continue;
            }
            Method attribute = type.getMethod("message");
            String template = (String) attribute.invoke(annotation);
            if (template.equals(attribute.getDefaultValue())) {
                continue;
            }
            assertThat(template).as(element.toString()).matches("\\{[\\w.]+}");
            String key = template.substring(1, template.length() - 1);
            assertThat(messages).as(element.toString()).containsKey(key);
            for (String placeholder : placeholders(messages.getProperty(key))) {
                assertThat(type.getMethod(placeholder)).as(key).isNotNull();
            }
            checked.add(key);
        }
    }

    private static List<String> placeholders(String message) {
        return PLACEHOLDER.matcher(message).results().map(m -> m.group(1)).sorted().toList();
    }

    private static Properties load(String path) throws IOException {
        Properties properties = new Properties() {

            @Override
            public synchronized Object put(Object key, Object value) {
                assertThat(containsKey(key)).as("duplicate key in %s: %s", path, key).isFalse();
                return super.put(key, value);
            }
        };
        try (InputStreamReader reader = new InputStreamReader(new ClassPathResource(path)
            .getInputStream(), StandardCharsets.UTF_8)) {
            properties.load(reader);
        }
        assertThat(properties).as(path).isNotEmpty();
        return properties;
    }
}

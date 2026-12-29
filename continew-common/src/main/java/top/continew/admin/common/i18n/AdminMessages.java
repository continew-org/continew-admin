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

package top.continew.admin.common.i18n;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.support.RequestContextUtils;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BaseException;
import top.continew.starter.core.exception.BusinessException;

import java.io.Serial;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;

/**
 * Admin 自有消息。异常保留中文诊断，仅在生成响应时按请求语言渲染；未知异常原样返回。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class AdminMessages {

    /**
     * Starter 限流异常仅携带注解原文；此自有常量同时保留其日志诊断。
     */
    public static final String CAPTCHA_RATE_LIMIT = "获取验证码操作太频繁，请稍后再试";

    private static final ResourceBundleMessageSource BUNDLES = createBundles();

    /**
     * 按当前请求语言解析稳定消息键；没有请求语言时使用简体中文。
     *
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     * @return 当前语言的提示
     */
    public static String text(String key, Object... args) {
        return new Detail(key, args).render(currentSource(), currentLocale());
    }

    /**
     * 枚举展示参数按外层消息的语言解析，缺译时保留原描述。
     *
     * @param dictionary 枚举字典标识
     * @param value 枚举常量
     * @param label 缺译时的原描述
     * @return 可按语言解析的枚举参数
     */
    public static MessageSourceResolvable enumLabel(String dictionary, Enum<?> value,
        String label) {
        return new DefaultMessageSourceResolvable(
            new String[] {"enum." + dictionary + "." + value.name()}, null, label);
    }

    /**
     * 条件成立时抛出业务异常（500）。
     *
     * @param failed 拒绝条件
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     */
    public static void check(boolean failed, String key, Object... args) {
        if (failed) {
            throw business(key, args);
        }
    }

    /**
     * 条件成立时抛出参数异常（400）。
     *
     * @param failed 拒绝条件
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     */
    public static void reject(boolean failed, String key, Object... args) {
        if (failed) {
            throw badRequest(key, args);
        }
    }

    /**
     * 创建带消息键和参数的业务异常，保留中文诊断。
     *
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     * @return 业务异常
     */
    public static BusinessException business(String key, Object... args) {
        return new Business(new Detail(key, args));
    }

    /**
     * 创建带消息键和参数的参数异常，保留中文诊断。
     *
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     * @return 参数异常
     */
    public static BadRequestException badRequest(String key, Object... args) {
        Detail detail = new Detail(key, args);
        return new BadRequest(detail.diagnostic(), detail);
    }

    /**
     * 日志或调用方依赖独立诊断时，仅响应按消息键和实际参数渲染。
     *
     * @param diagnostic 不随请求语言变化的诊断原文
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     * @return 参数异常
     */
    public static BadRequestException badRequestWithDiagnostic(String diagnostic, String key,
        Object... args) {
        return new BadRequest(diagnostic, new Detail(key, args));
    }

    /**
     * 创建带消息键和参数的基础异常，不丢失原始原因。
     *
     * @param cause 可空的异常原因
     * @param key 应用消息键
     * @param args 按下标插入的显示值
     * @return 基础异常
     */
    public static BaseException failure(Throwable cause, String key, Object... args) {
        return new Failure(cause, new Detail(key, args));
    }

    /**
     * 将业务拒绝转换成协议要求的异常类型，原诊断及其消息参数沿原因链保留。
     *
     * @param factory 协议异常工厂
     * @param reason 需要保留的业务原因
     * @param <T> 协议异常类型
     * @return 含原诊断的协议异常
     */
    public static <T extends RuntimeException> T wrap(Function<String, T> factory,
        Throwable reason) {
        T error = factory.apply(reason.getMessage());
        error.initCause(reason);
        return error;
    }

    /**
     * 只渲染显式携带的消息，包括适配为协议异常时沿用同一诊断的原因。
     *
     * @param error 待生成响应的异常
     * @return 用户可见提示，未知异常保留其原文
     */
    public static String response(Throwable error) {
        Throwable candidate = localizedCandidate(error);
        return candidate instanceof Localized localized
            ? localized.detail().render(currentSource(), currentLocale())
            : error.getMessage();
    }

    /**
     * 应用自有异常的稳定业务码（即消息键）；未知异常没有稳定码。
     *
     * @param error 待生成响应的异常
     * @return 消息键，未知异常返回 null
     */
    public static String code(Throwable error) {
        Throwable candidate = localizedCandidate(error);
        return candidate instanceof Localized localized ? localized.detail().getCode() : null;
    }

    /**
     * 提取被包装的本地化异常候选，避免重复包装时丢失消息键。
     *
     * @param error 异常对象
     * @return 可用的本地化异常
     */
    private static Throwable localizedCandidate(Throwable error) {
        if (!(error instanceof Localized) && error.getCause() instanceof Localized
            && Objects.equals(error.getMessage(), error.getCause().getMessage())) {
            return error.getCause();
        }
        return error;
    }

    /**
     * 解析当前请求语言环境，缺失时回退为简体中文。
     *
     * @return 当前语言环境
     */
    private static Locale currentLocale() {
        LocaleContext context = LocaleContextHolder.getLocaleContext();
        Locale locale = context == null ? null : context.getLocale();
        return locale == null ? Locale.SIMPLIFIED_CHINESE : locale;
    }

    /**
     * 优先从当前 Web 应用上下文取消息源，否则回退到内置资源束。
     *
     * @return 消息源
     */
    private static MessageSource currentSource() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            MessageSource source =
                RequestContextUtils.findWebApplicationContext(attrs.getRequest());
            if (source != null) {
                return source;
            }
        }
        return BUNDLES;
    }

    /**
     * 创建并配置内置消息资源束，加载国际化消息与校验提示。
     *
     * @return 消息资源束
     */
    private static ResourceBundleMessageSource createBundles() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasenames("i18n/messages", "i18n/business", "ValidationMessages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        return source;
    }

    private interface Localized {

        /**
         * 返回异常对应的结构化错误详情。
         *
         * @return 错误详情
         */
        Detail detail();
    }

    private static final class Detail extends DefaultMessageSourceResolvable {

        @Serial
        private static final long serialVersionUID = 1L;

        /**
         * 创建错误详情，保留消息键与原始占位参数。
         *
         * @param key 消息资源键
         * @param args 原始占位参数
         */
        Detail(String key, Object[] args) {
            // ID、字节数及用户名必须原样插入，不能套用 MessageFormat 的数字分组或作为模板二次解析。
            super(new String[] {key},
                Arrays.stream(args).map(arg -> arg instanceof MessageSourceResolvable
                    ? arg : String.valueOf(arg)).toArray());
        }

        /**
         * 以简体中文渲染稳定诊断文本。
         *
         * @return 诊断文本
         */
        String diagnostic() {
            return render(BUNDLES, Locale.SIMPLIFIED_CHINESE);
        }

        /**
         * 按指定消息源与语言渲染提示，缺失时回退内置资源与通用错误文案。
         *
         * @param source 消息源
         * @param locale 语言环境
         * @return 渲染后的提示
         */
        String render(MessageSource source, Locale locale) {
            String value = resolve(source, getCode(), getArguments(), locale);
            if (value != null) {
                return value;
            }
            String fallbackValue = resolve(BUNDLES, getCode(), getArguments(), locale);
            return fallbackValue != null
                ? fallbackValue
                : resolve(BUNDLES, "1", new Object[0], locale);
        }

        /**
         * 查找并渲染指定消息，消息不存在时返回 null。
         *
         * @param source 消息源
         * @param code 消息键
         * @param args 消息占位参数
         * @param locale 语言环境
         * @return 消息文本，不存在时为 null
         */
        private String resolve(MessageSource source, String code, Object[] args, Locale locale) {
            try {
                return source.getMessage(code, args, locale);
            } catch (NoSuchMessageException e) {
                return null;
            }
        }
    }

    @SuppressWarnings("java:S110")
    private static final class Business extends BusinessException implements Localized {

        @Serial
        private static final long serialVersionUID = 1L;
        private final Detail detail;

        /**
         * 创建携带错误详情的业务异常。
         *
         * @param detail 错误详情
         */
        Business(Detail detail) {
            super(detail.diagnostic());
            this.detail = detail;
        }

        @Override
        public Detail detail() {
            return detail;
        }
    }

    @SuppressWarnings("java:S110")
    private static final class BadRequest extends BadRequestException implements Localized {

        @Serial
        private static final long serialVersionUID = 1L;
        private final Detail detail;

        /**
         * 创建携带稳定诊断与错误详情的请求错误异常。
         *
         * @param diagnostic 稳定诊断文本
         * @param detail 错误详情
         */
        BadRequest(String diagnostic, Detail detail) {
            super(diagnostic);
            this.detail = detail;
        }

        @Override
        public Detail detail() {
            return detail;
        }
    }

    @SuppressWarnings("java:S110")
    private static final class Failure extends BaseException implements Localized {

        @Serial
        private static final long serialVersionUID = 1L;
        private final Detail detail;

        /**
         * 创建包装底层异常并保留错误详情的失败异常。
         *
         * @param cause 异常原因
         * @param detail 错误详情
         */
        Failure(Throwable cause, Detail detail) {
            super(detail.diagnostic(), cause);
            this.detail = detail;
        }

        @Override
        public Detail detail() {
            return detail;
        }
    }
}

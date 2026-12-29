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

package top.continew.admin.common.config.exception;

import cn.hutool.core.io.FileUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import tools.jackson.databind.exc.InvalidFormatException;
import top.continew.admin.common.exception.PasswordExpiredException;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BaseException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.ratelimiter.exception.RateLimiterException;
import top.continew.starter.web.model.R;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.Comparator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 全局异常处理器
 *
 * <p>
 * 本类覆盖 Starter 的全局兜底处理器，两个机制缺一不可：
 * </p>
 * <p>
 * 1. bean 名解耦：本类 bean 名（默认 {@code adminGlobalExceptionHandler}）必须区别于 Starter 的
 * {@code top.continew.starter.web.autoconfigure.response.GlobalExceptionHandler}（由
 * {@code GlobalResponseAutoConfiguration} 注册），启动配置开启了
 * {@code spring.main.allow-bean-definition-overriding}，同名时本类会被 Starter 定义静默覆盖，
 * 导致所有业务异常都退化成「服务器异常，请联系管理员」。
 * </p>
 * <p>
 * 2. {@code @Order(99)} 优先于 Starter 兜底处理器的 200：该优先级只在两者声明了相同异常类型时
 * 决定由哪个 handler 接管，不参与异常类型本身的匹配。
 * </p>
 *
 * @author Charles7c
 * @author echo
 * @since 3.3.0
 */
@Slf4j
@Order(99)
@RestControllerAdvice
public class AdminGlobalExceptionHandler {

    /**
     * 异常日志模板：[请求方法] 请求路径
     */
    private static final String LOG_REQUEST_TEMPLATE = "[{}] {}";

    /**
     * 客户端异常日志模板：[请求方法] 请求路径 - 异常信息
     *
     * <p>
     * 4xx 属于可预期的客户端错误（扫描探测、过期 Token、参数不合法等），打印完整堆栈既无诊断价值，
     * 又会被外部请求放大成同步的多 KB 日志写入，因此这类异常只记录 WARN 级别的摘要信息。
     * </p>
     */
    private static final String LOG_CLIENT_ERROR_TEMPLATE = "[{}] {} - {}";

    /**
     * Starter 限流器未提供消息键时的默认中文原文。
     */
    private static final String RATE_LIMIT_FALLBACK = "服务器限流异常，请稍候再试";

    /**
     * 请求体无法解析的错误码（同时作为消息键）。
     */
    private static final String CODE_BODY_INVALID = "http.body.invalid";

    /**
     * 参数类型不匹配的错误码（同时作为消息键）。
     */
    private static final String CODE_PARAMETER_TYPE_MISMATCH = "http.parameter.typeMismatch";

    private static final String CODE_UPLOAD_TOO_LARGE = "http.upload.tooLarge";

    private static final Pattern UPLOAD_LIMIT = Pattern.compile(
        "(?:larger than|maximum upload size exceeded|exceeds (?:its maximum permitted size of"
            + "|the configured maximum|the maximum size(?: of)?))"
            + "\\s*[(\\[]?(\\d+)?",
        Pattern.CASE_INSENSITIVE);

    /**
     * 自定义异常
     *
     * @param e       自定义异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(BaseException.class)
    public R handleBaseException(BaseException e, HttpServletRequest request) {
        log.error(LOG_REQUEST_TEMPLATE, request.getMethod(), request.getRequestURI(), e);
        if (e instanceof RateLimiterException) {
            if (AdminMessages.CAPTCHA_RATE_LIMIT.equals(e.getMessage())) {
                return R.fail("auth.captcha.rateLimited",
                    AdminMessages.text("auth.captcha.rateLimited"));
            }
            if (RATE_LIMIT_FALLBACK.equals(e.getMessage())) {
                return R.fail("http.rateLimited", AdminMessages.text("http.rateLimited"));
            }
        }
        return R.fail(code(e, String.valueOf(HttpStatus.INTERNAL_SERVER_ERROR.value())),
            AdminMessages.response(e));
    }

    /**
     * 业务异常
     *
     * @param e       业务异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(BusinessException.class)
    public R handleBusinessException(BusinessException e, HttpServletRequest request) {
        log.error(LOG_REQUEST_TEMPLATE, request.getMethod(), request.getRequestURI(), e);
        return R.fail(code(e, String.valueOf(HttpStatus.INTERNAL_SERVER_ERROR.value())),
            AdminMessages.response(e));
    }

    /**
     * 密码过期异常
     * <p>
     * 属于可预期的客户端状态（开启密码有效期策略后必然出现），用 WARN 且不打堆栈，避免刷满错误日志。
     * </p>
     *
     * @param e       密码过期异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(PasswordExpiredException.class)
    public R handlePasswordExpiredException(PasswordExpiredException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail(PasswordExpiredException.CODE, AdminMessages.text("auth.password.expired"));
    }

    /**
     * 自定义验证异常-错误请求
     * <p>
     * {@code ValidationUtils.throwIfXxx(xxx)}
     * </p>
     *
     * @param e       错误请求异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(BadRequestException.class)
    public R handleBadRequestException(BadRequestException e, HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail(code(e, String.valueOf(HttpStatus.BAD_REQUEST.value())),
            AdminMessages.response(e));
    }

    /**
     * 方法参数缺失异常
     * <p>
     * {@code @RequestParam} 参数缺失
     * </p>
     *
     * @param e       参数缺失异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public R handleMissingServletRequestParameterException(
        MissingServletRequestParameterException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail("http.parameter.missing",
            AdminMessages.text("http.parameter.missing", e.getParameterName()));
    }

    /**
     * 参数校验不通过异常
     * <p>
     * {@code @NotBlank}、{@code @NotNull} 等参数验证不通过
     * </p>
     *
     * @param e       参数校验不通过异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler({BindException.class, MethodArgumentNotValidException.class})
    public R handleBindException(BindException e, HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        var firstError = e.getFieldErrors().stream().findFirst().orElse(null);
        if (firstError == null) {
            return R.fail(CODE_BODY_INVALID, AdminMessages.text(CODE_BODY_INVALID));
        }
        // 查询参数绑定失败时 Spring 只给出英文转换异常，不能直接作为用户提示。
        if (firstError.isBindingFailure()) {
            return R.fail(CODE_PARAMETER_TYPE_MISMATCH,
                AdminMessages.text(CODE_PARAMETER_TYPE_MISMATCH, firstError.getField()));
        }
        return R.fail(String.valueOf(HttpStatus.BAD_REQUEST.value()),
            firstError.getDefaultMessage());
    }

    /**
     * 分组参数校验不通过异常
     * <p>
     * 控制器方法声明 {@code @Validated} 分组校验时，方法校验代理抛出此异常而非
     * {@code BindException}
     * </p>
     *
     * @param e       分组参数校验不通过异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public R handleConstraintViolationException(ConstraintViolationException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        var firstViolation = e.getConstraintViolations()
            .stream()
            .sorted(Comparator
                .comparing((ConstraintViolation<?> violation) -> violation.getPropertyPath()
                    .toString())
                .thenComparing(ConstraintViolation::getMessage))
            .findFirst()
            .orElse(null);
        if (firstViolation == null) {
            return R.fail(CODE_BODY_INVALID, AdminMessages.text(CODE_BODY_INVALID));
        }
        return R.fail(String.valueOf(HttpStatus.BAD_REQUEST.value()), firstViolation.getMessage());
    }

    /**
     * 方法参数类型不匹配异常
     * <p>
     * {@code @RequestParam} 参数类型不匹配
     * </p>
     *
     * @param e       参数类型不匹配异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public R handleMethodArgumentTypeMismatchException(MethodArgumentTypeMismatchException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail(CODE_PARAMETER_TYPE_MISMATCH,
            AdminMessages.text(CODE_PARAMETER_TYPE_MISMATCH, e.getName()));
    }

    /**
     * HTTP 消息不可读异常
     * <p>
     * 1.@RequestBody 缺失请求体<br />
     * 2.@RequestBody 实体内参数类型不匹配<br />
     * 3.请求体解析格式异常<br />
     * ...
     * </p>
     *
     * @param e       HTTP 消息不可读异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public R handleHttpMessageNotReadableException(HttpMessageNotReadableException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        // Jackson 3 反序列化参数类型不匹配时抛 InvalidFormatException，Spring MVC 将其包装为
        // HttpMessageNotReadableException 且 cause 链保留原始异常，据此还原出出错的具体取值
        if (e.getCause() instanceof InvalidFormatException invalidFormatException) {
            return R.fail(CODE_PARAMETER_TYPE_MISMATCH, AdminMessages
                .text(CODE_PARAMETER_TYPE_MISMATCH, invalidFormatException.getValue()));
        }
        return R.fail(CODE_BODY_INVALID, AdminMessages.text(CODE_BODY_INVALID));
    }

    /**
     * 文件上传异常-超过上传大小限制
     *
     * @param e       文件上传异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(MultipartException.class)
    public R handleMultipartException(MultipartException e, HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        boolean exceeded = false;
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof MaxUploadSizeExceededException maxSize) {
                exceeded = true;
                if (maxSize.getMaxUploadSize() >= 0) {
                    return uploadTooLarge(maxSize.getMaxUploadSize());
                }
            }
            String message = cause.getMessage();
            if (message == null) {
                continue;
            }
            Matcher matcher = UPLOAD_LIMIT.matcher(message);
            if (matcher.find()) {
                exceeded = true;
                if (matcher.group(1) != null) {
                    try {
                        return uploadTooLarge(Long.parseLong(matcher.group(1)));
                    } catch (NumberFormatException ignored) {
                        // 容器文案中的上限可能超出 long 范围。
                    }
                }
            }
        }
        if (exceeded) {
            return R.fail(CODE_UPLOAD_TOO_LARGE, AdminMessages.text("http.upload.limitUnknown"));
        }
        return R.fail("http.upload.invalid", AdminMessages.text("http.upload.invalid"));
    }

    /**
     * 构造文件过大失败响应，文案包含可读文件大小。
     *
     * @param limit 文件大小限制（字节）
     * @return 失败响应
     */
    private static R uploadTooLarge(long limit) {
        return R.fail(CODE_UPLOAD_TOO_LARGE, AdminMessages.text(CODE_UPLOAD_TOO_LARGE, FileUtil
            .readableFileSize(limit)));
    }

    /**
     * 请求 URL 不存在异常
     *
     * @param e       请求 URL 不存在异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(NoHandlerFoundException.class)
    public R handleNoHandlerFoundException(NoHandlerFoundException e, HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail("http.url.notFound", AdminMessages.text("http.url.notFound", request
            .getRequestURI()));
    }

    /**
     * 不支持的 HTTP 请求方法异常
     *
     * @param e       不支持的 HTTP 请求方法异常
     * @param request 当前请求
     * @return 统一错误响应
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public R handleHttpRequestMethodNotSupportedException(HttpRequestMethodNotSupportedException e,
        HttpServletRequest request) {
        log.warn(LOG_CLIENT_ERROR_TEMPLATE, request.getMethod(), request.getRequestURI(), e
            .getMessage());
        return R.fail("http.method.unsupported",
            AdminMessages.text("http.method.unsupported", e.getMethod()));
    }

    /**
     * 解析异常对应的稳定业务码，无法识别时返回兜底值。
     *
     * @param error 异常对象
     * @param fallback 兜底文本
     * @return 业务码
     */
    private static String code(Throwable error, String fallback) {
        String code = AdminMessages.code(error);
        return code == null ? fallback : code;
    }
}

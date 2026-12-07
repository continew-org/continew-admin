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

package top.continew.admin.config.satoken;

import cn.dev33.satoken.fun.SaParamFunction;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.convert.Convert;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import top.continew.admin.auth.constant.AuthConstants;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.support.ClientIpResolver;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.admin.auth.support.ClientPolicyCache.ClientBoundary;
import top.continew.admin.auth.support.RequestPaths;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.admin.open.util.OpenApiUtils;
import top.continew.starter.auth.refresh.token.api.AccessSessionValidator;
import top.continew.starter.auth.refresh.token.api.AuthAccountId;
import top.continew.starter.auth.refresh.token.enums.LogoutReasonEnum;
import top.continew.starter.auth.refresh.token.support.AccessTokenClaimsReader;
import top.continew.starter.core.util.ServletUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.json.jackson.util.JsonUtils;
import top.continew.starter.web.model.R;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;

/**
 * Sa-Token 扩展拦截器
 *
 * @author Charles7c
 * @author KAI
 * @since 3.4.0
 */
@Slf4j
public class SaExtensionInterceptor extends SaInterceptor {

    /**
     * 客户端 ID 令牌声明名，与登录时写入的声明保持一致
     */
    private static final String CLIENT_ID_CLAIM = "clientId";

    /**
     * 请求头中的客户端 ID，仅用于与令牌声明做一致性校验
     */
    private static final String CLIENT_ID_HEADER = "X-Client-Id";

    private final AccessSessionValidator accessSessionValidator;
    private final SessionActivityService sessionActivityService;
    private final ClientPolicyCache clientPolicyCache;
    private final ClientIpResolver clientIpResolver;
    private final LoginPasswordProperties loginPasswordProperties;
    private final MessageSource messages;

    public SaExtensionInterceptor(SaParamFunction<Object> auth,
        AccessSessionValidator accessSessionValidator,
        SessionActivityService sessionActivityService,
        ClientPolicyCache clientPolicyCache,
        ClientIpResolver clientIpResolver,
        LoginPasswordProperties loginPasswordProperties,
        MessageSource messages) {
        super(auth);
        this.accessSessionValidator = accessSessionValidator;
        this.sessionActivityService = sessionActivityService;
        this.clientPolicyCache = clientPolicyCache;
        this.clientIpResolver = clientIpResolver;
        this.loginPasswordProperties = loginPasswordProperties;
        this.messages = messages;
    }

    @Override
    public boolean preHandle(HttpServletRequest request,
        HttpServletResponse response,
        Object handler) throws Exception {
        try {
            return this.doPreHandle(request, response, handler);
        } catch (Exception e) {
            // Spring 只对 preHandle 返回 true 的拦截器回调 afterCompletion：异常路径清理链路已断，此处
            // 清除线程本地后原样抛出，避免上下文随池化线程残留；异常语义交由全局异常处理器
            UserContextHolder.clearContext();
            throw e;
        }
    }

    private boolean doPreHandle(HttpServletRequest request,
        HttpServletResponse response,
        Object handler) throws Exception {
        boolean flag = super.preHandle(request, response, handler);
        // AK/SK 请求已经由签名认证完成，不属于交互式登录 Session。
        if (!flag || OpenApiUtils.isSignParamExists() || !StpUtil.isLogin()) {
            return flag;
        }
        // 设置上下文
        UserContext userContext = UserContextHolder.getContext();
        // Sa-Token 只校验 Access Token 自身有效性；补充 Session 状态校验，确保用户、
        // 租户或客户端强制下线后，尚未自然过期的 Access Token 也不能继续访问。
        // 登录、刷新和退出都由认证服务依据请求体、Cookie 或令牌映射自行确定租户，不能
        // 使用当前请求残留的租户上下文做普通业务接口的跨租户校验。
        boolean authRequest = this.isAuthRequest(request);
        if (!authRequest) {
            String tokenValue = StpUtil.getTokenValue();
            // 失效原因区分被强退、被顶下线和普通失效，让客户端能给出准确的重新登录提示。
            String invalidReason = accessSessionValidator.getInvalidReason(tokenValue);
            if (invalidReason != null) {
                // preHandle 返回 false 时 afterCompletion 不再回调（Spring 只对已通过的
                // 拦截器回调），若不在此清除，上一请求写入的 UserContext 线程本地会残留
                // 在 Tomcat 池化线程上，被下一请求复用造成跨用户上下文串用。
                UserContextHolder.clearContext();
                R r = R.fail(String.valueOf(HttpStatus.UNAUTHORIZED.value()),
                    localizeInvalidReason(invalidReason));
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                this.writeShortCircuitResponse(response, r);
                return false;
            }
            // 先判定、后记录活跃，顺序反了会把最后活跃时间刷成本次请求时间，闲置永远判不出来。
            String sessionId = AccessTokenClaimsReader.resolveSessionIdQuietly(tokenValue);
            // 客户端信息只来自令牌声明：账号级 Session 里的 UserContext 不含客户端字段。
            String clientId = this.resolveClientId(tokenValue);
            if (clientId == null) {
                this.reject(response, HttpStatus.UNAUTHORIZED,
                    message("auth.session.expired", "您的登录状态已过期，请重新登录"));
                log.warn("令牌缺少客户端声明，拒绝访问：sessionId={}", sessionId);
                return false;
            }
            long idleTimeoutSeconds = clientPolicyCache.get(clientId).idleTimeoutSeconds();
            // 自助通道（改密、拉路由、取用户信息）不参与闲置判定，但仍记录活跃；阈值 0 直接短路。
            // 路径清单与密码过期放行共用（auth.password.excludes），维护时两者天然同步。
            boolean selfServicePath =
                idleTimeoutSeconds > 0
                    && SaRouter.isMatchCurrURI(loginPasswordProperties.getExcludes());
            if (!selfServicePath && sessionActivityService
                .isIdleExpired(sessionId, idleTimeoutSeconds)) {
                // 只拒绝本次请求，会话撤销统一由刷新路径完成。
                UserContextHolder.clearContext();
                R r = R.fail(String.valueOf(HttpStatus.UNAUTHORIZED.value()),
                    message("auth.session.idle", "长时间未操作，请重新登录"));
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                this.writeShortCircuitResponse(response, r);
                // 闲置用户可能停在某个页面持续轮询，仅记 DEBUG，避免刷满日志。
                log.debug("会话已闲置超时，拒绝访问：sessionId={}，闲置阈值={}秒", sessionId, idleTimeoutSeconds);
                return false;
            }
            ClientBoundary boundary = clientPolicyCache.getBoundary(clientId);
            if (this.violatesBoundary(request, response, boundary, clientId)) {
                return false;
            }
            sessionActivityService.touch(sessionId, clientId);
        }
        if (authRequest) {
            return true;
        }
        // 检查用户租户权限
        Long userTenantId = null;
        if (TenantContextHolder.isTenantEnabled()) {
            // UserContext 保存在用户级 SaSession，同一用户多租户并发登录时会被后一次
            // 登录覆盖；租户边界必须使用当前 Access Token 自身的会话上下文。
            userTenantId = currentTokenTenant();
            Long tenantId = TenantContextHolder.getTenantId();
            if (userTenantId == null || !userTenantId.equals(tenantId)) {
                // 见上方 401 短路的注释：必须在此清除线程本地，避免残留上下文复用。
                UserContextHolder.clearContext();
                R r = R.fail(String.valueOf(HttpStatus.FORBIDDEN.value()),
                    message("auth.session.tenantForbidden", "您当前没有访问该租户的权限"));
                response.setStatus(HttpStatus.FORBIDDEN.value());
                this.writeShortCircuitResponse(response, r);
                return false;
            }
        }
        if (userContext != null) {
            bindAccount(request, userTenantId);
        }
        return true;
    }

    private Long currentTokenTenant() {
        return Convert.toLong(StpUtil.getExtra(StpUtil.getTokenValue(), "tenantId"));
    }

    private void bindAccount(HttpServletRequest request, Long tenantId) {
        AuthAccountId account = AccountTypes.parseLoginId(StpUtil.getLoginIdDefaultNull());
        if (account == null) {
            return;
        }
        request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(AccountTypes
            .normalize(account.accountType()), account.userId(), tenantId));
    }

    private String localizeInvalidReason(String original) {
        // Starter 的校验接口返回原文，仅其已知注销原因有对应资源。
        for (LogoutReasonEnum reason : LogoutReasonEnum.values()) {
            if (reason.getMessage().equals(original)) {
                return message("auth.session." + reason.name(), original);
            }
        }
        return original;
    }

    private String message(String key, String fallback) {
        return messages.getMessage(key, null, fallback, LocaleContextHolder.getLocale());
    }

    private boolean isAuthRequest(HttpServletRequest request) {
        String requestUri = request.getRequestURI();
        String contextPath = request.getContextPath();
        String path = requestUri.substring(contextPath.length());
        return AuthConstants.LOGIN_URI.equals(path)
            || AuthConstants.REFRESH_URI.equals(path)
            || AuthConstants.LOGOUT_URI.equals(path);
    }

    /**
     * 写出拦截器短路响应
     *
     * <p>短路响应发生在 Spring 消息转换器介入之前，{@code ServletUtils.writeJson} 经 hutool write
     * 路径写出的 content-type 不携带 charset，{@code getWriter()} 会落到容器默认编码（Tomcat 为
     * ISO-8859-1），中文被替换为问号，必须在写出前显式指定 UTF-8。</p>
     *
     * @param response 响应对象
     * @param r        短路响应体
     */
    private void writeShortCircuitResponse(HttpServletResponse response, R r) {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        ServletUtils.writeJson(response, JsonUtils.toJsonStr(r));
    }

    /**
     * 解析当前令牌对应的客户端 ID
     *
     * <p>只取令牌自身的声明：客户端信息属于单次登录，{@link UserContext} 存在账号级的 SaSession 里，
     * 同一账号多端并发登录共享它，不携带客户端字段。</p>
     *
     * @param tokenValue 当前 Access Token
     * @return 客户端 ID，令牌没有该声明时返回 {@code null}
     */
    private String resolveClientId(String tokenValue) {
        try {
            Object claim = StpUtil.getExtra(tokenValue, CLIENT_ID_CLAIM);
            if (claim != null && !claim.toString().isBlank()) {
                return claim.toString();
            }
        } catch (Exception e) {
            log.debug("读取令牌中的客户端声明失败：{}", e.getMessage());
        }
        return null;
    }

    /**
     * 按客户端访问边界校验当前请求，违反时写出短路响应
     *
     * @param request  当前请求
     * @param response 当前响应
     * @param boundary 令牌所属客户端的访问边界
     * @param clientId 令牌声明的客户端 ID
     * @return {@code true}：已写出 401/403 响应，请求应被拦截
     */
    private boolean violatesBoundary(HttpServletRequest request,
        HttpServletResponse response,
        ClientBoundary boundary,
        String clientId) {
        // 请求头只做一致性校验：客户端自己填写，不构成安全边界，真正的边界是令牌声明。
        if (boundary.strictClientBinding() && !clientId.equals(request
            .getHeader(CLIENT_ID_HEADER))) {
            this.reject(response, HttpStatus.UNAUTHORIZED,
                message("auth.client.bindingMismatch", "请求头中的客户端标识与登录凭证不一致，请重新登录"));
            return true;
        }
        if (boundary.hasPathRules() && !this.isPathAllowed(request, boundary)) {
            this.reject(response, HttpStatus.FORBIDDEN,
                message("auth.client.pathForbidden", "该客户端无权访问此接口"));
            return true;
        }
        if (boundary.restrictsIp() && !boundary.allowsIp(clientIpResolver.resolve(request))) {
            this.reject(response, HttpStatus.FORBIDDEN,
                message("auth.client.ipForbidden", "当前来源 IP 不在该客户端允许的范围内"));
            return true;
        }
        return false;
    }

    /**
     * 判定请求路径是否被客户端的路径规则放行
     *
     * <p>拒绝规则优先。匹配对象是规范化后的路径（去路径参数、解码、折叠斜杠、解析点段），
     * 与 Web 容器最终路由的路径一致；拒绝规则同时匹配原始路径，规范化出现偏差时也只会多拒绝。
     * 路径无法规范化（百分号编码非法、含编码分号）一律视为不允许。</p>
     *
     * @param request  当前请求
     * @param boundary 客户端访问边界
     * @return 是否放行
     */
    private boolean isPathAllowed(HttpServletRequest request, ClientBoundary boundary) {
        String rawPath = request.getRequestURI().substring(request.getContextPath().length());
        String path = RequestPaths.normalize(rawPath);
        if (path == null) {
            return false;
        }
        if (SaRouter.isMatch(boundary.denyPaths(), path) || SaRouter.isMatch(boundary
            .denyPaths(), rawPath)) {
            return false;
        }
        return boundary.accessPaths().isEmpty() || SaRouter.isMatch(boundary.accessPaths(),
            path);
    }

    /**
     * 写出 401/403 短路响应
     *
     * <p>preHandle 返回 false 时 afterCompletion 不再回调，必须先清除线程本地上下文，见上方
     * 会话失效分支的说明。</p>
     *
     * @param response 当前响应
     * @param status   HTTP 状态
     * @param message  已本地化的提示文案
     */
    private void reject(HttpServletResponse response, HttpStatus status, String message) {
        UserContextHolder.clearContext();
        response.setStatus(status.value());
        this.writeShortCircuitResponse(response, R.fail(String.valueOf(status.value()),
            message));
    }

    @Override
    public void afterCompletion(HttpServletRequest request,
        HttpServletResponse response,
        Object handler,
        @Nullable Exception e) throws Exception {
        // 清除上下文
        try {
            super.afterCompletion(request, response, handler, e);
        } finally {
            UserContextHolder.clearContext();
        }
    }
}

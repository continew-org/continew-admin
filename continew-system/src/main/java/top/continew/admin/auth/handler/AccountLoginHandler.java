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

package top.continew.admin.auth.handler;

import cn.hutool.core.date.DatePattern;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.JakartaServletUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.support.DefaultMessageSourceResolvable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.AbstractLoginHandler;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.AccountLoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.system.enums.PasswordPolicyEnum;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.starter.cache.redisson.util.RedisUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 账号登录处理器
 *
 * @author KAI
 * @author Charles7c
 * @since 3.5.0
 */
@Component
@RequiredArgsConstructor
public class AccountLoginHandler extends AbstractLoginHandler<AccountLoginReq> {

    private final PasswordEncoder passwordEncoder;

    @Override
    public LoginResp login(AccountLoginReq req, ClientResp client,
        HttpServletRequest request,
        HttpServletResponse response) {
        // 解密密码
        String password =
            SecureUtils.decryptPasswordByRsaPrivateKey(req.getPassword(),
                "auth.password.decryptFailed");
        // 验证用户名密码
        String username = req.getUsername();
        UserDO user = userService.getByUsername(username);
        boolean isError =
            ObjectUtil.isNull(user) || !passwordEncoder.matches(password, user.getPassword());
        // 检查账号锁定状态
        this.checkUserLocked(req.getUsername(), request, isError);
        AdminMessages.reject(isError, "auth.login.credentialsInvalid");
        // 执行认证
        return super.authenticate(user, client, request, response);
    }

    @Override
    public void preLogin(AccountLoginReq req, ClientResp client,
        HttpServletRequest request) {
        super.preLogin(req, client, request);
        // 校验验证码
        int loginCaptchaEnabled = optionService.getValueByCode2Int("LOGIN_CAPTCHA_ENABLED");
        if (GlobalConstants.Boolean.YES.equals(loginCaptchaEnabled)) {
            AdminMessages.reject(StrUtil.isBlank(req.getCaptcha()), "validation.captcha.required");
            AdminMessages.reject(StrUtil.isBlank(req.getUuid()), "auth.captcha.idRequired");
            String captchaKey = CacheConstants.CAPTCHA_KEY_PREFIX + req.getUuid();
            String captcha = RedisUtils.get(captchaKey);
            AdminMessages.reject(StrUtil.isBlank(captcha), CAPTCHA_EXPIRED);
            RedisUtils.delete(captchaKey);
            AdminMessages.reject(!StrUtil.equalsIgnoreCase(req.getCaptcha(), captcha),
                CAPTCHA_ERROR);
        }
    }

    @Override
    public AuthTypeEnum getAuthType() {
        return AuthTypeEnum.ACCOUNT;
    }

    /**
     * 检测用户是否已被锁定
     *
     * @param username 用户名
     * @param request  请求对象
     * @param isError  是否登录失败
     */
    private void checkUserLocked(String username, HttpServletRequest request, boolean isError) {
        // 不锁定
        int maxErrorCount =
            optionService.getValueByCode2Int(PasswordPolicyEnum.PASSWORD_ERROR_LOCK_COUNT.name());
        if (maxErrorCount <= GlobalConstants.Boolean.NO) {
            return;
        }
        // 检测是否已被锁定
        String key = CacheConstants.USER_PASSWORD_ERROR_KEY_PREFIX
            + RedisUtils.formatKey(username, JakartaServletUtil
                .getClientIP(request));
        Integer currentErrorCount = ObjectUtil.defaultIfNull(RedisUtils.get(key), 0);
        if (currentErrorCount >= maxErrorCount) {
            throw AdminMessages.business("auth.password.locked", this.getUnlockTime(key));
        }
        // 登录成功清除计数
        if (!isError) {
            RedisUtils.delete(key);
            return;
        }
        // 登录失败递增计数
        currentErrorCount++;
        int lockMinutes =
            optionService.getValueByCode2Int(PasswordPolicyEnum.PASSWORD_ERROR_LOCK_MINUTES.name());
        RedisUtils.set(key, currentErrorCount, Duration.ofMinutes(lockMinutes));
        if (currentErrorCount >= maxErrorCount) {
            throw AdminMessages.business("auth.password.lockedAfterAttempts", maxErrorCount,
                lockMinutes, this.getUnlockTime(key));
        }
    }

    /**
     * 获取解锁时间
     *
     * @param key 键
     * @return 解锁时间
     */
    private MessageSourceResolvable getUnlockTime(String key) {
        long timeToLive = RedisUtils.getTimeToLive(key);
        if (timeToLive <= 0) {
            return new DefaultMessageSourceResolvable(null, null, "");
        }
        // 时间按业务时区计算；模板只排列显示字段，不以 JVM 默认时区重新解释时间戳。
        LocalDateTime time = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID)
            .plus(Duration.ofMillis(timeToLive));
        String[] fields = LocalDateTimeUtil.format(time, DatePattern.NORM_DATETIME_PATTERN)
            .split("[- :]");
        return new DefaultMessageSourceResolvable(new String[] {"auth.password.unlockTime"}, fields,
            LocalDateTimeUtil.format(time, DatePattern.CHINESE_DATE_TIME_PATTERN));
    }
}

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

import cn.hutool.core.util.StrUtil;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.AbstractLoginHandler;
import top.continew.admin.auth.enums.AuthTypeEnum;
import top.continew.admin.auth.model.req.PhoneLoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.starter.cache.redisson.util.RedisUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 手机号登录处理器
 *
 * @author KAI
 * @author Charles7c
 * @since 3.5.0
 */
@Component
public class PhoneLoginHandler extends AbstractLoginHandler<PhoneLoginReq> {

    @Override
    public LoginResp login(PhoneLoginReq req, ClientResp client,
        HttpServletRequest request,
        HttpServletResponse response) {
        // 验证手机号
        UserDO user = userService.getByPhone(req.getPhone());
        AdminMessages.reject(user == null, "auth.login.phoneNotLinked");
        // 执行认证
        return super.authenticate(user, client, request, response);
    }

    @Override
    public void preLogin(PhoneLoginReq req, ClientResp client,
        HttpServletRequest request) {
        super.preLogin(req, client, request);
        String phone = req.getPhone();
        String captchaKey = CacheConstants.CAPTCHA_KEY_PREFIX + phone;
        String captcha = RedisUtils.get(captchaKey);
        AdminMessages.reject(StrUtil.isBlank(captcha), CAPTCHA_EXPIRED);
        AdminMessages.reject(!StrUtil.equalsIgnoreCase(req.getCaptcha(), captcha), CAPTCHA_ERROR);
        RedisUtils.delete(captchaKey);
    }

    @Override
    public AuthTypeEnum getAuthType() {
        return AuthTypeEnum.PHONE;
    }
}

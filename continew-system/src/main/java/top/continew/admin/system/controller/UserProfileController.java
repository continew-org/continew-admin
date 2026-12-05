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

package top.continew.admin.system.controller;

import cn.dev33.satoken.exception.NotLoginException;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.util.StrUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import me.zhyd.oauth.model.AuthCallback;
import me.zhyd.oauth.model.AuthResponse;
import me.zhyd.oauth.model.AuthUser;
import me.zhyd.oauth.request.AuthRequest;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.system.enums.SocialSourceEnum;
import top.continew.admin.system.model.entity.user.UserSocialDO;
import top.continew.admin.system.model.req.user.UserBasicInfoUpdateReq;
import top.continew.admin.system.model.req.user.UserEmailUpdateReq;
import top.continew.admin.system.model.req.user.UserLocaleUpdateReq;
import top.continew.admin.system.model.req.user.UserPasswordUpdateReq;
import top.continew.admin.system.model.req.user.UserPhoneUpdateReq;
import top.continew.admin.system.model.resp.AvatarResp;
import top.continew.admin.system.model.resp.user.UserSocialBindResp;
import top.continew.admin.system.service.UserLocalePreferenceService;
import top.continew.admin.system.service.UserService;
import top.continew.admin.system.service.UserSocialService;
import top.continew.starter.auth.justauth.AuthRequestFactory;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.core.util.validation.ValidationUtils;
import top.continew.starter.validation.constraints.EnumValue;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.io.IOException;
import java.util.List;

/**
 * 个人信息 API
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Tag(name = "个人信息 API")
@Validated
@RestController
@RequiredArgsConstructor
@RequestMapping("/user/profile")
public class UserProfileController {

    private static final String DECRYPT_FAILED = "auth.password.currentDecryptFailed";
    private static final String CAPTCHA_EXPIRED = "auth.captcha.expired";
    private final UserService userService;
    private final UserLocalePreferenceService localePreferences;
    private final UserSocialService userSocialService;
    // 第三方登录为可选能力，未启用时 Starter 不注册 AuthRequestFactory，故惰性获取
    private final ObjectProvider<AuthRequestFactory> authRequestFactoryProvider;

    /**
     * 修改头像
     *
     * @param avatarFile 头像文件
     * @return 新头像 URL
     */
    @Operation(summary = "修改头像", description = "用户修改个人头像")
    @PatchMapping("/avatar")
    public AvatarResp updateAvatar(
        @NotNull(message = "{validation.user.avatar.required}") MultipartFile avatarFile)
        throws IOException {
        AdminMessages.reject(avatarFile.isEmpty(), "validation.user.avatar.required");
        String newAvatar = userService.updateAvatar(avatarFile, UserContextHolder.getUserId());
        return AvatarResp.builder().avatar(newAvatar).build();
    }

    /**
     * 修改基础信息
     *
     * @param req 基础信息
     */
    @Operation(summary = "修改基础信息", description = "修改用户基础信息")
    @PatchMapping("/basic/info")
    public void updateBasicInfo(@RequestBody @Valid UserBasicInfoUpdateReq req) {
        userService.updateBasicInfo(req, UserContextHolder.getUserId());
    }

    /**
     * 修改当前已认证账号的语言偏好。
     *
     * @param req 语言偏好
     * @param account 经登录会话和租户校验的账号
     * @since 5.0.0
     */
    @Operation(summary = "修改语言偏好", description = "修改本人的界面语言")
    @PatchMapping("/locale")
    public void updateLocale(@RequestBody @Valid UserLocaleUpdateReq req,
        @Parameter(hidden = true) @RequestAttribute(
            name = UserLocalePreferenceService.ACCOUNT_ATTRIBUTE,
            required = false) UserLocalePreferenceService.Account account) {
        if (account == null) {
            throw new NotLoginException("需要本人登录凭据", StpUtil.TYPE, NotLoginException.NOT_TOKEN);
        }
        localePreferences.update(account, req.locale());
    }

    /**
     * 修改密码
     *
     * @param req 当前密码和新密码
     */
    @Operation(summary = "修改密码", description = "修改用户登录密码")
    @PatchMapping("/password")
    public void updatePassword(@RequestBody @Valid UserPasswordUpdateReq req) {
        // 三方用户（无密码）设置初始密码时，旧密码为空，无需校验
        String oldPassword = StrUtil.isNotBlank(req.getOldPassword())
            ? SecureUtils.decryptPasswordByRsaPrivateKey(req.getOldPassword(), DECRYPT_FAILED)
            : null;
        String newPassword =
            SecureUtils.decryptPasswordByRsaPrivateKey(req.getNewPassword(),
                "auth.password.newDecryptFailed");
        userService.updatePassword(oldPassword, newPassword, UserContextHolder.getUserId());
    }

    /**
     * 修改手机号
     *
     * @param req 当前密码、新手机号和验证码
     */
    @Operation(summary = "修改手机号", description = "修改手机号")
    @PatchMapping("/phone")
    public void updatePhone(@RequestBody @Valid UserPhoneUpdateReq req) {
        String oldPassword = StrUtil.isNotBlank(req.getOldPassword())
            ? SecureUtils.decryptPasswordByRsaPrivateKey(req.getOldPassword(), DECRYPT_FAILED)
            : null;
        String captchaKey = CacheConstants.CAPTCHA_KEY_PREFIX + req.getPhone();
        String captcha = RedisUtils.get(captchaKey);
        AdminMessages.reject(StrUtil.isBlank(captcha), CAPTCHA_EXPIRED);
        AdminMessages.reject(!StrUtil.equalsIgnoreCase(req.getCaptcha(), captcha),
            "auth.captcha.incorrect");
        RedisUtils.delete(captchaKey);
        userService.updatePhone(req.getPhone(), oldPassword, UserContextHolder.getUserId());
    }

    /**
     * 修改邮箱
     *
     * @param req 当前密码、新邮箱和验证码
     */
    @Operation(summary = "修改邮箱", description = "修改用户邮箱")
    @PatchMapping("/email")
    public void updateEmail(@RequestBody @Valid UserEmailUpdateReq req) {
        String oldPassword = StrUtil.isNotBlank(req.getOldPassword())
            ? SecureUtils.decryptPasswordByRsaPrivateKey(req.getOldPassword(), DECRYPT_FAILED)
            : null;
        String captchaKey = CacheConstants.CAPTCHA_KEY_PREFIX + req.getEmail();
        String captcha = RedisUtils.get(captchaKey);
        AdminMessages.reject(StrUtil.isBlank(captcha), CAPTCHA_EXPIRED);
        AdminMessages.reject(!StrUtil.equalsIgnoreCase(req.getCaptcha(), captcha),
            "auth.captcha.incorrect");
        RedisUtils.delete(captchaKey);
        userService.updateEmail(req.getEmail(), oldPassword, UserContextHolder.getUserId());
    }

    /**
     * 查询绑定的三方账号
     *
     * @return 三方账号绑定列表
     */
    @Operation(summary = "查询绑定的三方账号", description = "查询绑定的三方账号")
    @GetMapping("/social")
    public List<UserSocialBindResp> listSocialBind() {
        List<UserSocialDO> socialBinds =
            userSocialService.listByUserId(UserContextHolder.getUserId());
        return CollUtils.mapToList(socialBinds, userSocial -> {
            String source = userSocial.getSource();
            UserSocialBindResp userSocialBind = new UserSocialBindResp();
            userSocialBind.setSource(source);
            userSocialBind.setDescription(SocialSourceEnum.valueOf(source).getDescription());
            return userSocialBind;
        });
    }

    /**
     * 绑定三方账号
     *
     * @param source 第三方平台来源
     * @param callback 三方回调信息
     */
    @Operation(summary = "绑定三方账号", description = "绑定三方账号")
    @Parameter(name = "source", description = "来源", example = "gitee", in = ParameterIn.PATH)
    @PostMapping("/social/{source}")
    public void bindSocial(
        @PathVariable @EnumValue(value = SocialSourceEnum.class,
            message = "{validation.social.platform.invalid}") String source,
        @RequestBody AuthCallback callback) {
        AuthRequestFactory authRequestFactory = authRequestFactoryProvider.getIfAvailable();
        AdminMessages.reject(authRequestFactory == null, "auth.social.disabled");
        AuthRequest authRequest = authRequestFactory.getAuthRequest(source);
        AuthResponse<AuthUser> response = authRequest.login(callback);
        ValidationUtils.throwIf(!response.ok(), response.getMsg());
        AuthUser authUser = response.getData();
        userSocialService.bind(authUser, UserContextHolder.getUserId());
    }

    @Operation(summary = "解绑三方账号", description = "解绑三方账号")
    @Parameter(name = "source", description = "来源", example = "gitee", in = ParameterIn.PATH)
    @DeleteMapping("/social/{source}")
    public void unbindSocial(@PathVariable String source) {
        userSocialService.deleteBySourceAndUserId(source, UserContextHolder.getUserId());
    }
}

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

package top.continew.admin.common.util;

import cn.hutool.core.codec.Base64;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.ReUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import lombok.extern.slf4j.Slf4j;
import top.continew.admin.common.config.RsaProperties;
import top.continew.admin.common.constant.RegexConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.util.ExceptionUtils;

/**
 * 加密/解密工具类
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Slf4j
public class SecureUtils {

    /**
     * 工具类禁止实例化。
     */
    private SecureUtils() {
    }

    /**
     * 公钥加密
     *
     * @param data 要加密的内容
     * @return 加密后的内容
     */
    public static String encryptByRsaPublicKey(String data) {
        String publicKey = RsaProperties.publicKey();
        AdminMessages.reject(StrUtil.isBlank(publicKey), "auth.rsa.publicKeyRequired");
        return encryptByRsaPublicKey(data, publicKey);
    }

    /**
     * 公钥加密
     *
     * @param data      要加密的内容
     * @param publicKey 公钥
     * @return 加密后的内容
     */
    public static String encryptByRsaPublicKey(String data, String publicKey) {
        return new String(SecureUtil.rsa(null, publicKey).encrypt(data, KeyType.PublicKey),
            CharsetUtil.CHARSET_UTF_8);
    }

    /**
     * 私钥解密
     *
     * @param data 要解密的内容（Base64 加密过）
     * @return 解密后的内容
     */
    public static String decryptByRsaPrivateKey(String data) {
        String privateKey = RsaProperties.privateKey();
        AdminMessages.reject(StrUtil.isBlank(privateKey), "auth.rsa.privateKeyRequired");
        return decryptByRsaPrivateKey(data, privateKey);
    }

    /**
     * 私钥解密
     *
     * @param data       要解密的内容（Base64 加密过）
     * @param privateKey 私钥
     * @return 解密后的内容
     */
    public static String decryptByRsaPrivateKey(String data, String privateKey) {
        return new String(SecureUtil.rsa(privateKey, null)
            .decrypt(Base64.decode(data), KeyType.PrivateKey), CharsetUtil.CHARSET_UTF_8);
    }

    /**
     * 解密密码
     *
     * @param encryptedPasswordByRsaPublicKey 密码（已被 Rsa 公钥加密）
     * @param errorMsg                        错误信息
     * @return 解密后的密码
     */
    public static String decryptPasswordByRsaPrivateKey(String encryptedPasswordByRsaPublicKey,
        String errorMsg) {
        return decryptPasswordByRsaPrivateKey(encryptedPasswordByRsaPublicKey, errorMsg, false);
    }

    /**
     * 解密密码
     *
     * @param encryptedPasswordByRsaPublicKey 密码（已被 Rsa 公钥加密）
     * @param errorMsg                        错误信息
     * @param isVerifyPattern                 是否验证密码格式
     * @return 解密后的密码
     */
    public static String decryptPasswordByRsaPrivateKey(String encryptedPasswordByRsaPublicKey,
        String errorMsg,
        boolean isVerifyPattern) {
        String rawPassword = ExceptionUtils.exToNull(
            () -> decryptByRsaPrivateKey(encryptedPasswordByRsaPublicKey),
            e -> log.error("RSA 解密失败", e));
        if (StrUtil.isBlank(rawPassword)) {
            if ("auth.password.decryptFailed".equals(errorMsg)
                || "auth.password.currentDecryptFailed".equals(errorMsg)
                || "auth.password.newDecryptFailed".equals(errorMsg)) {
                throw AdminMessages.badRequest(errorMsg);
            }
            throw new BadRequestException(errorMsg);
        }
        if (isVerifyPattern) {
            AdminMessages.reject(!ReUtil
                .isMatch(RegexConstants.PASSWORD, rawPassword), "auth.password.format");
        }
        return rawPassword;
    }
}

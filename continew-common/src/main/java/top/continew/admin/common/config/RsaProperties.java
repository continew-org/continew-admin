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

package top.continew.admin.common.config;

import cn.hutool.extra.spring.SpringUtil;

/**
 * RSA 配置属性
 *
 * @author Zheng Jie（ELADMIN）
 * @author Charles7c
 * @since 1.0.0
 */
public class RsaProperties {

    /**
     * 获取 RSA 私钥
     *
     * @return 私钥（未配置时为 {@code null}）
     * @since 5.0.0
     */
    public static String privateKey() {
        return SpringUtil.getProperty("continew-starter.encrypt.field.private-key");
    }

    /**
     * 获取 RSA 公钥
     *
     * @return 公钥（未配置时为 {@code null}）
     * @since 5.0.0
     */
    public static String publicKey() {
        return SpringUtil.getProperty("continew-starter.encrypt.field.public-key");
    }

    /**
     * 工具类禁止实例化。
     */
    private RsaProperties() {
    }
}

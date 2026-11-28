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

package top.continew.admin.open.sign;

import cn.dev33.satoken.secure.SaSecureUtil;
import cn.dev33.satoken.sign.template.SaSignTemplate;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.open.model.entity.AppDO;
import top.continew.admin.open.service.AppService;

import java.util.Map;

/**
 * API 参数签名算法
 *
 * @author chengzi
 * @author Charles7c
 * @since 3.4.0
 */
@Component
@RequiredArgsConstructor
public class OpenApiSignTemplate extends SaSignTemplate {

    private final AppService appService;
    public static final String ACCESS_KEY = "accessKey";

    @Override
    public void checkParamMap(Map<String, String> signParams) {
        // 获取必须的参数
        String timestampValue = signParams.get(timestamp);
        String nonceValue = signParams.get(nonce);
        String signValue = signParams.get(sign);
        String accessKeyValue = signParams.get(ACCESS_KEY);

        // 校验
        AdminMessages.reject(StrUtil.isBlank(timestampValue), "open.sign.timestampRequired");
        AdminMessages.reject(StrUtil.isBlank(nonceValue), "open.sign.nonceRequired");
        AdminMessages.reject(StrUtil.isBlank(signValue), "open.sign.signatureRequired");
        AdminMessages.reject(StrUtil.isBlank(accessKeyValue), "open.sign.accessKeyRequired");
        AppDO app = appService.getByAccessKey(accessKeyValue);
        AdminMessages.reject(app == null, "open.sign.invalidAccessKey");
        AdminMessages.reject(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, app.getStatus()),
            "open.app.disabled");
        AdminMessages.reject(app.isExpired(), "open.app.expired");

        // 依次校验三个参数
        super.checkTimestamp(Long.parseLong(timestampValue));
        super.checkNonce(nonceValue);
        signParams.put(key, app.getSecretKey());
        super.checkSign(signParams, signValue);
    }

    @Override
    public String createSign(Map<String, ?> signParams) {
        AdminMessages.reject(ObjectUtil.isEmpty(signParams.get(key)), "open.sign.secretMissing");
        // 移除 sign 参数
        signParams.remove(sign);
        // 计算签名
        return SaSecureUtil.md5(super.joinParamsDictSort(signParams));
    }
}

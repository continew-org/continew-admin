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

package top.continew.admin.common.context;

import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.servlet.JakartaServletUtil;
import lombok.Data;
import lombok.NoArgsConstructor;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.starter.core.util.ExceptionUtils;
import top.continew.starter.core.util.IpUtils;
import top.continew.starter.core.util.ServletUtils;

import jakarta.servlet.http.HttpServletRequest;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 会话上下文
 *
 * <p>单次登录（一个 Access Token）的属性，签发时写入令牌声明，读取时从当前令牌还原。与之相对，
 * {@link UserContext} 是账号级上下文，存在按登录标识共享的 SaSession 里，同一账号多端并发登录
 * 共用一份，因此客户端、登录来源等随登录变化的字段只能放在这里。</p>
 *
 * @author Charles7c
 * @author KAI
 * @since 5.0.0
 */
@Data
@NoArgsConstructor
public class SessionContext implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * IP
     */
    private String ip;

    /**
     * IP 归属地
     */
    private String address;

    /**
     * 浏览器
     */
    private String browser;

    /**
     * 操作系统
     */
    private String os;

    /**
     * 登录时间
     */
    private LocalDateTime loginTime;

    /**
     * 登录时确定的租户 ID。
     *
     * <p>该字段随 Access Token 保存，用于在线用户强退等按令牌维度的租户边界校验；
     * 不能只依赖用户级 SaSession，因为同一用户可能同时存在多个租户会话。</p>
     */
    private Long tenantId;

    /**
     * 登录时使用的客户端 ID。
     *
     * <p>客户端 ID 是令牌级属性，只从令牌声明读取：同一账号多端并发登录时，账号级 Session
     * 里只能保存最后一次登录的值。</p>
     */
    private String clientId;

    /**
     * 登录时使用的客户端类型，与客户端 ID 同为令牌级属性。
     */
    private String clientType;

    public SessionContext(HttpServletRequest request, Long tenantId) {
        this.ip = JakartaServletUtil.getClientIP(request);
        this.address = ExceptionUtils.exToNull(() -> IpUtils.getIpv4Address(this.ip));
        this.setBrowser(ServletUtils.getBrowser(request));
        this.setLoginTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        this.setOs(StrUtil.subBefore(ServletUtils.getOs(request), " or", false));
        this.tenantId = tenantId;
    }
}

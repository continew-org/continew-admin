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

package top.continew.admin.system.model.req;

import cn.sticki.spel.validator.constrain.SpelNotNull;
import cn.sticki.spel.validator.jakarta.SpelValid;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.enums.LogoutModeEnum;
import top.continew.admin.system.enums.ReplacedRangeEnum;
import top.continew.starter.auth.refresh.token.enums.RefreshTokenModeEnum;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 客户端创建或修改请求参数
 *
 * @author KAI
 * @author Charles7c
 * @author KAI
 * @since 3.5.0
 */
@Data
@SpelValid
@Schema(description = "客户端创建或修改请求参数")
public class ClientReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 客户端名称
     */
    @Schema(description = "客户端名称", example = "管理后台")
    @NotBlank(message = "{validation.client.name.required}")
    @Length(max = 50, message = "{validation.client.name.maxLength}")
    private String name;

    /**
     * 客户端语义标识
     */
    @Schema(description = "客户端语义标识（小写字母、数字、短横线，以字母或数字开头）", example = "admin-pc")
    @Pattern(regexp = "^([a-z0-9][a-z0-9-]{0,49})?$", message = "{validation.client.key.pattern}")
    private String clientKey;

    /**
     * 客户端类型
     */
    @Schema(description = "客户端类型", example = "PC")
    @NotBlank(message = "{validation.client.type.required}")
    @Length(max = 32, message = "{validation.client.type.maxLength}")
    private String clientType;

    /**
     * 账号类型
     */
    @Schema(description = "账号类型（取值于已注册的账号体系，新增时缺省为 SYS_USER，修改时缺省表示不变）",
        example = "SYS_USER")
    private String accountType;

    /**
     * 认证类型
     */
    @Schema(description = "认证类型", example = "ACCOUNT")
    @NotEmpty(message = "{validation.auth.type.required}")
    private List<String> authType;

    /**
     * Token 最低活跃频率（单位：秒，-1：不限制，永不冻结）
     */
    @Schema(description = "Token 最低活跃频率（单位：秒，-1：不限制，永不冻结）", example = "1800")
    @NotNull(message = "{validation.client.tokenActivity.required}")
    private Long activeTimeout;

    /**
     * Token 有效期（单位：秒，-1：永不过期）
     */
    @Schema(description = "Token 有效期（单位：秒，-1：永不过期）", example = "86400")
    @NotNull(message = "{validation.client.tokenTtl.required}")
    private Long timeout;

    /**
     * Refresh Token 绝对有效期（单位：秒）
     */
    @Schema(description = "Refresh Token 有效期（单位：秒）", example = "2592000")
    @NotNull(message = "{validation.client.refreshTtl.required}")
    @Min(value = 60, message = "{validation.client.refreshTtl.min}")
    @Max(value = 315360000, message = "{validation.client.refreshTtl.max}")
    private Long refreshTokenTimeout;

    /**
     * Refresh Token 闲置失效（单位：秒，0：不限制）
     */
    @Schema(description = "Refresh Token 闲置失效（单位：秒，0：不限制，建议不小于 Token 最低活跃频率）",
        example = "14400")
    @Min(value = 0, message = "{validation.client.refreshIdle.min}")
    @Max(value = 315360000, message = "{validation.client.refreshIdle.max}")
    private Long refreshTokenIdleTimeout;

    /**
     * Refresh Token 传输模式
     */
    @Schema(description = "Refresh Token 传输模式", example = "COOKIE")
    @NotNull(message = "{validation.client.refreshTransport.required}")
    private RefreshTokenModeEnum refreshTokenMode;

    /**
     * 是否允许同一账号多地同时登录（true：允许；false：新登录挤掉旧登录）
     */
    @Schema(description = "是否允许同一账号多地同时登录", example = "true")
    @NotNull(message = "{validation.client.concurrentLogin.required}")
    private Boolean isConcurrent;

    /**
     * 顶人下线的范围
     */
    @Schema(description = "顶人下线的范围", example = "ALL_DEVICE_TYPE")
    @SpelNotNull(condition = "#this.isConcurrent == false",
        message = "{validation.client.replaceScope.invalid}")
    private ReplacedRangeEnum replacedRange;

    /**
     * 同一账号最大登录数量（-1：不限制，只有在 isConcurrent=true，isShare=false 时才有效）
     */
    @Schema(description = "同一账号最大登录数量", example = "-1")
    @NotNull(message = "{validation.client.maxLogins.required}")
    private Integer maxLoginCount;

    /**
     * 溢出人数的下线方式
     */
    @Schema(description = "溢出人数的下线方式", example = "KICKOUT")
    @SpelNotNull(condition = "#this.maxLoginCount != -1",
        message = "{validation.client.overflowMode.invalid}")
    private LogoutModeEnum overflowLogoutMode;

    /**
     * 允许访问的接口路径
     */
    @Schema(description = "允许访问的接口路径（Ant 风格，空：不限制）", example = "[\"/system/**\"]")
    @Size(max = 50, message = "{validation.client.list.maxSize}")
    private List<String> accessPath;

    /**
     * 拒绝访问的接口路径
     */
    @Schema(description = "拒绝访问的接口路径（Ant 风格，优先于允许路径）", example = "[\"/system/user/**\"]")
    @Size(max = 50, message = "{validation.client.list.maxSize}")
    private List<String> denyPath;

    /**
     * 允许的来源 IP
     */
    @Schema(description = "允许的来源 IP（单个 IPv4 / IPv6 或 CIDR，空：不限制）",
        example = "[\"203.0.113.0/24\"]")
    @Size(max = 50, message = "{validation.client.list.maxSize}")
    private List<String> ipWhitelist;

    /**
     * 是否要求请求头客户端 ID 与令牌一致
     */
    @Schema(description = "是否要求请求头 X-Client-Id 与令牌中的客户端 ID 一致", example = "false")
    private Boolean strictClientBinding;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 客户端 ID
     */
    @Schema(hidden = true)
    private String clientId;
}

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

package top.continew.admin.system.model.resp;

import cn.idev.excel.annotation.ExcelIgnoreUnannotated;
import cn.idev.excel.annotation.ExcelProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.admin.common.base.model.resp.BaseDetailResp;
import top.continew.admin.common.config.excel.DictExcelProperty;
import top.continew.admin.common.config.excel.ExcelDictConverter;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.enums.LogoutModeEnum;
import top.continew.admin.system.enums.ReplacedRangeEnum;
import top.continew.starter.auth.refresh.token.enums.RefreshTokenModeEnum;
import top.continew.starter.excel.converter.ExcelBaseEnumConverter;
import top.continew.starter.excel.converter.ExcelListConverter;

import java.io.Serial;
import java.util.List;

/**
 * 客户端响应参数
 *
 * @author KAI
 * @author Charles7c
 * @since 3.5.0
 */
@Data
@ExcelIgnoreUnannotated
@Schema(description = "客户端响应参数")
public class ClientResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 客户端 ID
     */
    @Schema(description = "客户端 ID", example = "ef51c9a3e9046c4f2ea45142c8a8344a")
    @ExcelProperty(value = "客户端 ID", order = 2)
    private String clientId;

    /**
     * 客户端名称
     */
    @Schema(description = "客户端名称", example = "管理后台")
    @ExcelProperty(value = "客户端名称", order = 3)
    private String name;

    /**
     * 客户端语义标识
     */
    @Schema(description = "客户端语义标识", example = "admin-pc")
    @ExcelProperty(value = "客户端语义标识", order = 20)
    private String clientKey;

    /**
     * 客户端类型（取值于字典 client_type）
     */
    @Schema(description = "客户端类型（取值于字典 client_type）", example = "PC")
    @ExcelProperty(value = "客户端类型", converter = ExcelDictConverter.class, order = 5)
    @DictExcelProperty("client_type")
    private String clientType;

    /**
     * 账号类型
     */
    @Schema(description = "账号类型", example = "SYS_USER")
    @ExcelProperty(value = "账号类型", order = 21)
    private String accountType;

    /**
     * 认证类型
     */
    @Schema(description = "认证类型", example = "ACCOUNT")
    @ExcelProperty(value = "认证类型", converter = ExcelListConverter.class, order = 4)
    private List<String> authType;

    /**
     * Token 最低活跃频率（单位：秒，-1：不限制，永不冻结）
     */
    @Schema(description = "Token 最低活跃频率（单位：秒，-1：不限制，永不冻结）", example = "1800")
    @ExcelProperty(value = "Token 最低活跃频率", order = 6)
    private Long activeTimeout;

    /**
     * Token 有效期（单位：秒，-1：永不过期）
     */
    @Schema(description = "Token 有效期（单位：秒，-1：永不过期）", example = "86400")
    @ExcelProperty(value = "Token 有效期", order = 7)
    private Long timeout;

    /**
     * Refresh Token 绝对有效期（单位：秒）
     */
    @Schema(description = "Refresh Token 有效期（单位：秒）", example = "2592000")
    @ExcelProperty(value = "Refresh Token 有效期", order = 8)
    private Long refreshTokenTimeout;

    /**
     * Refresh Token 闲置失效（单位：秒，0：不限制）
     */
    @Schema(description = "Refresh Token 闲置失效（单位：秒，0：不限制）", example = "14400")
    @ExcelProperty(value = "Refresh Token 闲置失效", order = 9)
    private Long refreshTokenIdleTimeout;

    /**
     * Refresh Token 传输模式
     */
    @Schema(description = "Refresh Token 传输模式", example = "COOKIE")
    @ExcelProperty(value = "Refresh Token 传输模式", converter = ExcelBaseEnumConverter.class,
        order = 10)
    private RefreshTokenModeEnum refreshTokenMode;

    /**
     * 是否允许同一账号多地同时登录（true：允许；false：新登录挤掉旧登录）
     */
    @Schema(description = "是否允许同一账号多地同时登录", example = "true")
    @ExcelProperty(value = "是否允许同一账号多地同时登录", order = 11)
    private Boolean isConcurrent;

    /**
     * 顶人下线的范围
     */
    @Schema(description = "顶人下线的范围", example = "ALL_DEVICE_TYPE")
    @ExcelProperty(value = "顶人下线的范围", converter = ExcelBaseEnumConverter.class, order = 12)
    private ReplacedRangeEnum replacedRange;

    /**
     * 同一账号最大登录数量（-1：不限制，只有在 isConcurrent=true，isShare=false 时才有效）
     */
    @Schema(description = "同一账号最大登录数量", example = "-1")
    @ExcelProperty(value = "同一账号最大登录数量", order = 13)
    private Integer maxLoginCount;

    /**
     * 溢出人数的下线方式
     */
    @Schema(description = "溢出人数的下线方式", example = "KICKOUT")
    @ExcelProperty(value = "溢出人数的下线方式", converter = ExcelBaseEnumConverter.class, order = 14)
    private LogoutModeEnum overflowLogoutMode;

    /**
     * 允许访问的接口路径
     */
    @Schema(description = "允许访问的接口路径（Ant 风格，空：不限制）", example = "[\"/system/**\"]")
    @ExcelProperty(value = "允许访问的接口路径", converter = ExcelListConverter.class, order = 16)
    private List<String> accessPath;

    /**
     * 拒绝访问的接口路径
     */
    @Schema(description = "拒绝访问的接口路径（Ant 风格，优先于允许路径）", example = "[\"/system/user/**\"]")
    @ExcelProperty(value = "拒绝访问的接口路径", converter = ExcelListConverter.class, order = 17)
    private List<String> denyPath;

    /**
     * 允许的来源 IP
     */
    @Schema(description = "允许的来源 IP（单个 IPv4 / IPv6 或 CIDR，空：不限制）",
        example = "[\"203.0.113.0/24\"]")
    @ExcelProperty(value = "允许的来源 IP", converter = ExcelListConverter.class, order = 18)
    private List<String> ipWhitelist;

    /**
     * 是否要求请求头客户端 ID 与令牌一致
     */
    @Schema(description = "是否要求请求头 X-Client-Id 与令牌中的客户端 ID 一致", example = "false")
    @ExcelProperty(value = "是否强制客户端绑定", order = 19)
    private Boolean strictClientBinding;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    @ExcelProperty(value = "状态", converter = ExcelBaseEnumConverter.class, order = 15)
    private DisEnableStatusEnum status;
}

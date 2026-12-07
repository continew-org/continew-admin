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

package top.continew.admin.system.model.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.extension.handlers.JacksonTypeHandler;
import lombok.Data;
import top.continew.admin.common.base.model.entity.BaseDO;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.enums.LogoutModeEnum;
import top.continew.admin.system.enums.ReplacedRangeEnum;
import top.continew.starter.auth.refresh.token.enums.RefreshTokenModeEnum;

import java.io.Serial;
import java.util.List;

/**
 * 客户端实体
 *
 * @author KAI
 * @author Charles7c
 * @author KAI
 * @since 3.5.0
 */
@Data
@TableName(value = "sys_client", autoResultMap = true)
public class ClientDO extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 客户端 ID
     */
    private String clientId;

    /**
     * 客户端名称
     */
    private String name;

    /**
     * 客户端语义标识（如 admin-pc），为空表示未设置
     *
     * <p>唯一索引含该列，库中只能存 NULL 而不能存空串：修改时空串表示清除，由 Service 写入 NULL。</p>
     */
    @TableField(updateStrategy = FieldStrategy.NOT_EMPTY)
    private String clientKey;

    /**
     * 客户端类型
     */
    private String clientType;

    /**
     * 账号类型，决定客户端登录的用户表与认证方式
     */
    private String accountType;

    /**
     * 登录类型
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> authType;

    /**
     * Token 最低活跃频率（单位：秒，-1：不限制，永不冻结）
     */
    private Long activeTimeout;

    /**
     * Token 有效期（单位：秒，-1：永不过期）
     */
    private Long timeout;

    /**
     * Refresh Token 绝对有效期（单位：秒），轮换不会延长该期限
     */
    private Long refreshTokenTimeout;

    /**
     * Refresh Token 闲置失效（单位：秒，0：不限制）
     */
    private Long refreshTokenIdleTimeout;

    /**
     * Refresh Token 传输模式：浏览器使用 COOKIE，App / 小程序使用 BODY
     */
    private RefreshTokenModeEnum refreshTokenMode;

    /**
     * 是否允许同一账号多地同时登录（true：允许；false：新登录挤掉旧登录）
     */
    private Boolean isConcurrent;

    /**
     * 顶人下线的范围
     */
    private ReplacedRangeEnum replacedRange;

    /**
     * 同一账号最大登录数量（-1：不限制，只有在 isConcurrent=true，isShare=false 时才有效）
     */
    private Integer maxLoginCount;

    /**
     * 溢出人数的下线方式
     */
    private LogoutModeEnum overflowLogoutMode;

    /**
     * 允许访问的接口路径（Ant 风格，空：不限制）
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> accessPath;

    /**
     * 拒绝访问的接口路径（Ant 风格，优先于允许路径）
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> denyPath;

    /**
     * 允许的来源 IP（单个 IPv4 / IPv6 或 CIDR，空：不限制）
     */
    @TableField(typeHandler = JacksonTypeHandler.class)
    private List<String> ipWhitelist;

    /**
     * 是否要求请求头 X-Client-Id 与令牌中的客户端 ID 一致
     */
    private Boolean strictClientBinding;

    /**
     * 状态
     */
    private DisEnableStatusEnum status;
}

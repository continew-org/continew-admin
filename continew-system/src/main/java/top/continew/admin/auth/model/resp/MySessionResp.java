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

package top.continew.admin.auth.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 个人登录设备响应参数
 *
 * <p>面向登录用户本人，不包含用户名、昵称与租户信息，也不返回令牌等敏感字段。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
@Data
@Schema(description = "个人登录设备响应参数")
public class MySessionResp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 登录会话 ID
     */
    @Schema(description = "登录会话 ID", example = "Zm9vYmFyYmF6cXV4MTIzNA")
    private String sessionId;

    /**
     * 账号类型
     */
    @Schema(description = "账号类型", example = "SYS_USER")
    private String accountType;

    /**
     * 是否当前会话
     */
    @Schema(description = "是否当前会话", example = "true")
    private Boolean current;

    /**
     * 客户端 ID
     */
    @Schema(description = "客户端 ID", example = "ef51c9a3e9046c4f2ea45142c8a8344a")
    private String clientId;

    /**
     * 客户端类型
     */
    @Schema(description = "客户端类型", example = "PC")
    private String clientType;

    /**
     * 登录 IP
     */
    @Schema(description = "登录 IP", example = "")
    private String ip;

    /**
     * IP 归属地
     */
    @Schema(description = "IP 归属地", example = "中国北京北京市")
    private String address;

    /**
     * 浏览器
     */
    @Schema(description = "浏览器", example = "Chrome 115.0.0.0")
    private String browser;

    /**
     * 操作系统
     */
    @Schema(description = "操作系统", example = "Windows 10")
    private String os;

    /**
     * 登录时间
     */
    @Schema(description = "登录时间", example = "2023-08-08 08:08:08", type = "string")
    private LocalDateTime loginTime;

    /**
     * 最后活跃时间
     *
     * <p>只统计业务请求。WebSocket 消息、令牌刷新和退出登录不计入活跃，页面挂着不代表人在操作。</p>
     */
    @Schema(description = "最后活跃时间", example = "2023-08-08 08:08:08", type = "string")
    private LocalDateTime lastActiveTime;

    /**
     * 最后活跃时间是否精确
     *
     * <p>为 false 表示该会话没有活跃记录，时间按最近刷新时间推算，展示时需要提示是估算值。</p>
     */
    @Schema(description = "最后活跃时间是否精确（false 表示按最近刷新时间推算）", example = "true")
    private Boolean activeTimeExact;

    /**
     * 会话到期时间
     *
     * <p>这是登录后最长能维持的时间（绝对有效期），不会因令牌轮换而延长。</p>
     */
    @Schema(description = "会话到期时间（绝对有效期）", example = "2023-09-07 08:08:08", type = "string")
    private LocalDateTime sessionExpireTime;

    /**
     * 是否在线
     */
    @Schema(description = "是否在线", example = "true")
    private Boolean online;

    /**
     * 是否已闲置超时
     *
     * <p>由服务端判定，客户端不要用本地时钟比较。</p>
     */
    @Schema(description = "是否已闲置超时", example = "false")
    private Boolean idleExpired;
}

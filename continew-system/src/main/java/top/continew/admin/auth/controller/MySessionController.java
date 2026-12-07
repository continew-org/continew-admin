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

package top.continew.admin.auth.controller;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.convert.Convert;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.auth.model.resp.MySessionResp;
import top.continew.admin.auth.service.MySessionService;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.starter.auth.refresh.token.api.AuthSessionConstants;
import top.continew.starter.log.annotation.Log;

import java.util.List;

/**
 * 个人登录设备 API
 *
 * @author KAI
 * @since 5.0.0
 */
@Tag(name = "个人登录设备 API")
@Log(module = "认证会话")
@RestController
@RequiredArgsConstructor
@RequestMapping("/auth/sessions")
public class MySessionController {

    private final MySessionService mySessionService;

    /**
     * 查询当前用户的登录设备列表
     *
     * @return 有效登录会话列表，按登录时间倒序
     */
    @Operation(summary = "查询登录设备列表", description = "查询当前用户的登录设备列表")
    @GetMapping
    public List<MySessionResp> list() {
        UserContext account = UserContextHolder.getContext();
        return mySessionService.list(account.getAccountType(), account.getId(), this
            .currentSessionId());
    }

    /**
     * 下线指定的登录设备
     *
     * @param sessionId 登录会话 ID
     */
    @Operation(summary = "下线登录设备", description = "下线当前用户的指定登录设备")
    @Parameter(name = "sessionId", description = "登录会话 ID",
        example = "Zm9vYmFyYmF6cXV4MTIzNA",
        in = ParameterIn.PATH)
    @DeleteMapping("/{sessionId}")
    public void revoke(@PathVariable String sessionId) {
        UserContext account = UserContextHolder.getContext();
        mySessionService.revoke(account.getAccountType(), account.getId(), sessionId, this
            .currentSessionId());
    }

    /**
     * 下线除当前设备外的全部登录设备
     *
     * @return 下线的设备数量
     */
    @Operation(summary = "下线其他登录设备", description = "下线当前用户除当前设备外的全部登录设备")
    @DeleteMapping("/others")
    public Integer revokeOthers() {
        UserContext account = UserContextHolder.getContext();
        return mySessionService.revokeOthers(account.getAccountType(), account.getId(), this
            .currentSessionId());
    }

    /**
     * 从当前 Access Token 的会话声明读取登录会话 ID
     *
     * @return 当前登录会话 ID
     */
    private String currentSessionId() {
        return Convert.toStr(StpUtil.getExtra(StpUtil.getTokenValue(),
            AuthSessionConstants.SESSION_ID_CLAIM));
    }
}

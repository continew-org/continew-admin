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

package top.continew.admin.auth.service;

import top.continew.admin.auth.model.req.LoginReq;
import top.continew.admin.auth.model.resp.LoginResp;
import top.continew.admin.auth.model.resp.RouteResp;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Locale;

/**
 * 认证业务接口
 *
 * @author Charles7c
 * @since 1.0.0
 */
public interface AuthService {

    /**
     * 登录
     *
     * @param req  请求参数
     * @param request  请求对象
     * @param response 响应对象
     * @return 登录响应参数
     */
    LoginResp login(LoginReq req, HttpServletRequest request,
        HttpServletResponse response);

    /**
     * 使用菜单主标题构建路由树。
     *
     * @param userId 用户 ID
     * @return 路由树
     */
    List<RouteResp> buildRouteTree(Long userId);

    /**
     * 构建路由树
     *
     * @param userId 用户 ID
     * @param locale 本次请求的规范语言
     * @return 路由树
     * @since 5.0.0
     */
    default List<RouteResp> buildRouteTree(Long userId, Locale locale) {
        return buildRouteTree(userId);
    }
}

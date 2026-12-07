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

import top.continew.admin.auth.model.resp.MySessionResp;

import java.util.List;

/**
 * 个人登录设备业务接口
 *
 * @author KAI
 * @since 5.0.0
 */
public interface MySessionService {

    /**
     * 查询当前用户的有效登录会话
     *
     * @param userId           用户 ID
     * @param currentSessionId 当前登录会话 ID
     * @return 登录会话列表，按登录时间倒序
     */
    List<MySessionResp> list(Long userId, String currentSessionId);

    /**
     * 下线当前用户的指定会话
     *
     * @param userId           用户 ID
     * @param sessionId        待下线的登录会话 ID
     * @param currentSessionId 当前登录会话 ID
     */
    void revoke(Long userId, String sessionId, String currentSessionId);

    /**
     * 下线当前用户除当前会话外的全部会话
     *
     * @param userId           用户 ID
     * @param currentSessionId 当前登录会话 ID
     * @return 下线的会话数量
     */
    int revokeOthers(Long userId, String currentSessionId);
}

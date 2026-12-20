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

package top.continew.admin.auth.support;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

/**
 * 用户会话上下文写入的串行化锁
 *
 * <p>与会话刷新、登录及撤销共用 Starter 的用户策略锁键，保证在线会话快照的读取、重算与写入
 * 在同一互斥区间内完成，避免延迟回调或并发刷新把旧快照覆盖到新状态上。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class UserContextLock {

    private final RefreshSessionStore refreshSessionStore;

    /**
     * 在用户策略锁内执行动作
     *
     * @param userId 用户 ID
     * @param action 动作
     */
    public void execute(Long userId, Runnable action) {
        try (AuthPolicyLock ignored = refreshSessionStore.lockUserPolicy(userId)) {
            action.run();
        }
    }
}

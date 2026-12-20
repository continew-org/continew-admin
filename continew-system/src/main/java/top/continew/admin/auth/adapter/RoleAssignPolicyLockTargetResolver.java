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

package top.continew.admin.auth.adapter;

import org.springframework.stereotype.Component;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;

import java.util.Collection;
import java.util.Objects;

/**
 * 将角色分配用户参数解析为认证会话策略锁目标
 *
 * <p>角色分配只改变参数中指定用户的关联，锁范围仅取本次分配的用户，不枚举角色成员，
 * 避免与并发分配互相持有对方成员锁或在提交回调中反向获取成员锁形成死锁。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
public class RoleAssignPolicyLockTargetResolver implements AuthPolicyLockTargetResolver {

    @Override
    public Collection<AuthPolicyLockTarget> resolve(Object[] args) {
        if (args.length < 2 || !(args[0] instanceof Long)
            || !(args[1] instanceof Collection<?> values)) {
            throw new IllegalArgumentException("认证角色分配策略锁参数无效");
        }
        return values.stream()
            .filter(Long.class::isInstance)
            .map(Long.class::cast)
            .filter(Objects::nonNull)
            .distinct()
            .map(AuthPolicyLockTarget::user)
            .toList();
    }
}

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
import top.continew.admin.auth.support.RolePolicyLockTargetResolver;

import java.util.Collection;
import java.util.List;

/**
 * 将首个角色 ID 参数解析为角色策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
public class RoleArgumentPolicyLockTargetResolver implements RolePolicyLockTargetResolver {

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args.length == 0 || !(args[0] instanceof Long roleId)) {
            throw new IllegalArgumentException("认证角色策略锁参数无效");
        }
        return List.of(roleId);
    }
}

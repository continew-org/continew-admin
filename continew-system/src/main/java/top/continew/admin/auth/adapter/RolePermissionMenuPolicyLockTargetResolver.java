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
import top.continew.admin.auth.support.MenuPolicyLockTargetResolver;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;

import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 将角色功能权限请求中的菜单解析为菜单策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
public class RolePermissionMenuPolicyLockTargetResolver
    implements MenuPolicyLockTargetResolver {

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args.length < 2 || !(args[0] instanceof Long)
            || !(args[1] instanceof RolePermissionUpdateReq req)) {
            throw new IllegalArgumentException("菜单策略锁参数无效");
        }
        List<Long> menuIds = req.getMenuIds();
        if (menuIds == null) {
            return List.of();
        }
        return menuIds.stream().filter(Objects::nonNull).distinct().toList();
    }
}

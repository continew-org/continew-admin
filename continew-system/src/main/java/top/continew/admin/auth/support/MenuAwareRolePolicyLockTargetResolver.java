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

import java.util.Collection;

/**
 * 复用本轮已解析菜单目标的角色级策略锁目标解析器
 *
 * @author Charles7c
 * @since 5.0.0
 */
public interface MenuAwareRolePolicyLockTargetResolver extends RolePolicyLockTargetResolver {

    /**
     * 按已解析菜单 ID 集合解析本次操作需要锁定的角色 ID 集合
     *
     * @param args    方法参数
     * @param menuIds 本轮已锁定的菜单 ID 集合
     * @return 角色 ID 集合
     */
    Collection<Long> resolve(Object[] args, Collection<Long> menuIds);
}

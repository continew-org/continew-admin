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

import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.entity.MenuDO;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 菜单策略锁的级联菜单目标支持
 *
 * @author Charles7c
 * @since 5.0.0
 */
final class MenuPolicyLockSupport {

    private MenuPolicyLockSupport() {
    }

    static List<Long> resolveCascadingMenuIds(MenuMapper menuMapper,
        Collection<Long> menuIds) {
        List<Long> roots = menuIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (roots.isEmpty()) {
            return List.of();
        }
        List<Long> cascadingMenuIds = new ArrayList<>(roots);
        List<Long> frontier = roots;
        while (!frontier.isEmpty()) {
            List<Long> children = menuMapper.lambdaQuery()
                .select(MenuDO::getId)
                .in(MenuDO::getParentId, frontier)
                .list()
                .stream()
                .map(MenuDO::getId)
                .filter(Objects::nonNull)
                .toList();
            if (children.isEmpty()) {
                break;
            }
            cascadingMenuIds.addAll(children);
            frontier = children;
        }
        return cascadingMenuIds;
    }
}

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

package top.continew.admin.system.util;

import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.entity.MenuDO;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 菜单级联关系工具
 *
 * @author Charles7c
 * @since 5.0.0
 */
public final class MenuCascadeUtils {

    /**
     * 工具类禁止实例化。
     */
    private MenuCascadeUtils() {
    }

    /**
     * 解析菜单及其全部后代的去重 ID 列表
     *
     * @param menuMapper 菜单 Mapper
     * @param menuIds    根菜单 ID 集合
     * @return 级联菜单 ID 列表
     * @throws IllegalStateException 菜单层级存在循环引用时抛出
     */
    public static List<Long> resolveCascadingMenuIds(MenuMapper menuMapper,
        Collection<Long> menuIds) {
        if (menuIds == null) {
            return List.of();
        }
        List<Long> roots = menuIds.stream()
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (roots.isEmpty()) {
            return List.of();
        }
        if (roots.contains(GlobalConstants.ROOT_PARENT_ID)) {
            throw new IllegalArgumentException("菜单级联根 ID 不能包含根节点");
        }
        LinkedHashSet<Long> visited = new LinkedHashSet<>(roots);
        Map<Long, Long> parentById = new HashMap<>();
        List<Long> frontier = roots;
        while (!frontier.isEmpty()) {
            frontier = collectNextFrontier(menuMapper, frontier, visited, parentById);
        }
        checkNoCycle(visited, parentById);
        return List.copyOf(visited);
    }

    /**
     * 逐层查询菜单子节点并收集下一层需要展开的 ID。
     *
     * @param menuMapper 菜单 Mapper
     * @param frontier 当前层级菜单 ID 列表
     * @param visited 已访问 ID 集合
     * @param parentById 菜单 ID 到父级 ID 的映射
     * @return 下一层菜单 ID 列表
     */
    private static List<Long> collectNextFrontier(MenuMapper menuMapper,
        List<Long> frontier,
        Set<Long> visited,
        Map<Long, Long> parentById) {
        List<MenuDO> children = menuMapper.lambdaQuery()
            .select(MenuDO::getId, MenuDO::getParentId)
            .in(MenuDO::getParentId, frontier)
            .list();
        List<Long> nextFrontier = new ArrayList<>();
        for (MenuDO child : children) {
            if (child == null || child.getId() == null) {
                continue;
            }
            if (child.getParentId() != null) {
                parentById.put(child.getId(), child.getParentId());
            }
            if (visited.add(child.getId())) {
                nextFrontier.add(child.getId());
            }
        }
        return nextFrontier;
    }

    /**
     * 解析菜单的全部上级菜单 ID（不含自身与虚拟根节点）
     *
     * @param menuMapper 菜单 Mapper
     * @param menuId     菜单 ID
     * @return 上级菜单 ID 列表
     * @throws IllegalStateException 菜单层级存在循环引用时抛出
     */
    public static List<Long> resolveAncestorMenuIds(MenuMapper menuMapper, Long menuId) {
        if (menuId == null || GlobalConstants.ROOT_PARENT_ID.equals(menuId)) {
            return List.of();
        }
        List<MenuDO> chain = menuMapper.selectAncestorsById(menuId);
        if (chain == null || chain.isEmpty()) {
            return List.of();
        }
        return collectAncestorIds(chain, menuId);
    }

    /**
     * 从祖先链解析指定菜单的全部祖先 ID 并检测循环。
     *
     * @param chain 菜单祖先链
     * @param menuId 菜单 ID
     * @return 祖先菜单 ID 列表
     */
    private static List<Long> collectAncestorIds(List<MenuDO> chain, Long menuId) {
        LinkedHashSet<Long> ancestors = new LinkedHashSet<>();
        Set<Long> visited = new HashSet<>();
        visited.add(menuId);
        MenuDO last = chain.get(0);
        for (int i = 1; i < chain.size(); i++) {
            MenuDO node = chain.get(i);
            if (!hasId(node)) {
                continue;
            }
            recordAncestor(node.getId(), visited, ancestors);
            last = node;
        }
        appendTerminalAncestor(last, visited, ancestors);
        return List.copyOf(ancestors);
    }

    /**
     * 判断菜单实体是否包含有效 ID。
     *
     * @param menu 菜单信息
     * @return 是否包含有效 ID
     */
    private static boolean hasId(MenuDO menu) {
        return menu != null && menu.getId() != null;
    }

    /**
     * 记录已访问祖先，重复访问时抛出菜单循环异常。
     *
     * @param menuId 菜单 ID
     * @param visited 已访问 ID 集合
     * @param ancestors 祖先菜单 ID 集合
     */
    private static void recordAncestor(Long menuId,
        Set<Long> visited,
        LinkedHashSet<Long> ancestors) {
        if (!visited.add(menuId)) {
            throw new IllegalStateException("菜单层级存在循环引用，无法解析上级菜单");
        }
        ancestors.add(menuId);
    }

    /**
     * 补充祖先链末端菜单的父级祖先。
     *
     * @param last 祖先链末端菜单
     * @param visited 已访问 ID 集合
     * @param ancestors 祖先菜单 ID 集合
     */
    private static void appendTerminalAncestor(MenuDO last,
        Set<Long> visited,
        LinkedHashSet<Long> ancestors) {
        if (last == null) {
            return;
        }
        Long parentId = last.getParentId();
        if (parentId == null || GlobalConstants.ROOT_PARENT_ID.equals(parentId)) {
            return;
        }
        recordAncestor(parentId, visited, ancestors);
    }

    /**
     * 校验菜单父级关系不存在循环引用。
     *
     * @param menuIds 菜单 ID 集合
     * @param parentById 菜单 ID 到父级 ID 的映射
     */
    private static void checkNoCycle(Set<Long> menuIds, Map<Long, Long> parentById) {
        Set<Long> checked = new HashSet<>();
        for (Long menuId : menuIds) {
            Set<Long> path = new HashSet<>();
            Long current = menuId;
            while (current != null && !GlobalConstants.ROOT_PARENT_ID.equals(current)) {
                if (!path.add(current)) {
                    throw new IllegalStateException("菜单层级存在循环引用，无法解析级联菜单");
                }
                if (checked.contains(current)) {
                    break;
                }
                current = parentById.get(current);
            }
            checked.addAll(path);
        }
    }
}

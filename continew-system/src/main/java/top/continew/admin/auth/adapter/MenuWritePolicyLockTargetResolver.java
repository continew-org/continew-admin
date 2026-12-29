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

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.continew.admin.auth.support.MenuPolicyLockTargetResolver;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.util.MenuCascadeUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 将菜单新增或修改参数解析为菜单策略锁目标
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Component
@RequiredArgsConstructor
public class MenuWritePolicyLockTargetResolver implements MenuPolicyLockTargetResolver {

    private final MenuMapper menuMapper;

    @Override
    public Collection<Long> resolve(Object[] args) {
        if (args == null || args.length == 0 || !(args[0] instanceof MenuReq req)) {
            throw new IllegalArgumentException("菜单策略锁参数无效");
        }
        Long selfId = resolveSelfId(args);
        Long parentId = resolveParentId(req, selfId);
        List<Long> menuIds = new ArrayList<>();
        addMenuId(menuIds, parentId);
        addAncestorMenuIds(menuIds, parentId, selfId);
        addMenuId(menuIds, selfId);
        return menuIds.stream().distinct().toList();
    }

    /**
     * 从拦截器参数中解析当前菜单 ID，无法提供时返回 null。
     *
     * @param args 拦截器方法参数
     * @return 当前菜单 ID
     */
    private static Long resolveSelfId(Object[] args) {
        if (args.length <= 1) {
            return null;
        }
        if (!(args[1] instanceof Long menuId)) {
            throw new IllegalArgumentException("菜单策略锁参数无效");
        }
        return menuId;
    }

    /**
     * 解析菜单目标父级 ID，更新场景参数未指定时回查现有菜单父级。
     *
     * @param req 菜单请求参数
     * @param selfId 当前菜单 ID
     * @return 父级菜单 ID
     */
    private Long resolveParentId(MenuReq req, Long selfId) {
        Long parentId = req.getParentId();
        if (parentId != null || selfId == null) {
            return parentId;
        }
        MenuDO existingMenu = menuMapper.selectById(selfId);
        return existingMenu == null ? null : existingMenu.getParentId();
    }

    /**
     * 将指定父级的全部祖先菜单 ID 加入集合，循环引用时抛出业务异常。
     *
     * @param menuIds 菜单 ID 集合
     * @param parentId 父级 ID
     * @param selfId 当前菜单 ID
     */
    private void addAncestorMenuIds(List<Long> menuIds, Long parentId, Long selfId) {
        if (parentId == null || GlobalConstants.ROOT_PARENT_ID.equals(parentId)) {
            return;
        }
        try {
            menuIds.addAll(MenuCascadeUtils.resolveAncestorMenuIds(menuMapper, parentId));
        } catch (IllegalStateException e) {
            throw AdminMessages.business("system.menu.parentInvalid",
                selfId != null ? selfId : parentId);
        }
    }

    /**
     * 将非空且非根节点的菜单 ID 加入集合。
     *
     * @param menuIds 菜单 ID 集合
     * @param menuId 菜单 ID
     */
    private static void addMenuId(List<Long> menuIds, Long menuId) {
        if (menuId != null && !GlobalConstants.ROOT_PARENT_ID.equals(menuId)) {
            menuIds.add(menuId);
        }
    }
}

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

package top.continew.admin.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.tree.Tree;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.MenuDeletePolicyLockTargetResolver;
import top.continew.admin.auth.adapter.MenuRolePolicyLockTargetResolver;
import top.continew.admin.auth.adapter.MenuUpdateRolePolicyLockTargetResolver;
import top.continew.admin.auth.adapter.MenuWritePolicyLockTargetResolver;
import top.continew.admin.auth.adapter.NoAuthPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.NoRolePolicyLockTargetResolver;
import top.continew.admin.auth.support.AuthPolicyWriteLockContext;
import top.continew.admin.auth.support.AuthPolicyWriteLockWithRecheck;
import top.continew.admin.common.api.tenant.PackageMenuApi;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.enums.MenuTypeEnum;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.model.dto.UserPermissionDTO;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.query.MenuQuery;
import top.continew.admin.system.model.req.MenuReq;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.util.MenuCascadeUtils;
import top.continew.admin.system.util.MenuPermissionChangeUtils;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 菜单业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class MenuServiceImpl
    extends BaseServiceImpl<MenuMapper, MenuDO, MenuResp, MenuResp, MenuQuery, MenuReq>
    implements MenuService {

    private static final String MENU_PARENT_INVALID_MESSAGE = "system.menu.parentInvalid";
    private static final int USER_CONTEXT_REFRESH_BATCH_SIZE = 500;

    private final TenantExtensionProperties tenantExtensionProperties;
    @Lazy
    @Resource
    private RoleService roleService;
    @Lazy
    @Resource
    private RoleMenuService roleMenuService;
    @Lazy
    @Resource
    private PackageMenuApi packageMenuApi;
    @Lazy
    @Resource
    private TenantApi tenantApi;

    @Override
    public List<Tree<Long>> tree(MenuQuery query, SortQuery sortQuery, boolean isSimple) {
        if (TenantContextHolder.isTenantEnabled() && !tenantExtensionProperties.isDefaultTenant()) {
            query = query == null ? new MenuQuery() : query;
            query.setExcludeMenuIdList(this.listExcludeTenantMenu());
        }
        return this.tree(query, sortQuery, isSimple, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = NoAuthPolicyLockTargetResolver.class,
        role = NoRolePolicyLockTargetResolver.class,
        menu = MenuWritePolicyLockTargetResolver.class)
    public Long create(MenuReq req) {
        SharedTranslationGuard.check(req.getTitleEn(), "system:menu:create",
            tenantExtensionProperties);
        Long parentId = req.getParentId() == null
            ? GlobalConstants.ROOT_PARENT_ID
            : req.getParentId();
        req.setParentId(parentId);
        AuthPolicyWriteLockContext.requireMenusLocked(this.checkParent(parentId, null));
        this.checkTitleRepeat(req.getTitle(), parentId, null);
        // 目录和菜单的组件名称不能重复
        if (!MenuTypeEnum.BUTTON.equals(req.getType())) {
            this.checkNameRepeat(req.getName(), null);
        }
        // 目录类型菜单，默认为 Layout
        if (MenuTypeEnum.DIR.equals(req.getType())) {
            req.setComponent(StrUtil.blankToDefault(req.getComponent(), "Layout"));
        }
        Long id = super.create(req);
        evictRoleMenusAfterCommit();
        return id;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = NoAuthPolicyLockTargetResolver.class,
        role = MenuUpdateRolePolicyLockTargetResolver.class,
        menu = MenuWritePolicyLockTargetResolver.class)
    public void update(MenuReq req, Long id) {
        SharedTranslationGuard.check(req.getTitleEn(), "system:menu:update",
            tenantExtensionProperties);
        MenuDO oldMenu = super.getById(id);
        Long parentId = req.getParentId();
        if (parentId == null) {
            parentId = oldMenu.getParentId() == null
                ? GlobalConstants.ROOT_PARENT_ID
                : oldMenu.getParentId();
        }
        List<Long> menuLockTargets = new ArrayList<>(this.checkParent(parentId, id));
        menuLockTargets.add(id);
        AuthPolicyWriteLockContext.requireMenusLocked(menuLockTargets);
        this.checkTitleRepeat(req.getTitle(), parentId, id);
        // 目录和菜单的组件名称不能重复
        if (!MenuTypeEnum.BUTTON.equals(req.getType())) {
            this.checkNameRepeat(req.getName(), id);
        }
        AdminMessages.check(ObjectUtil.notEqual(req.getType(), oldMenu.getType()),
            "system.menu.typeImmutable");
        boolean permissionAffecting = MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu);
        super.update(req, id);
        String titleEn = req.getTitleEn();
        if (titleEn != null) {
            baseMapper.lambdaUpdate().eq(MenuDO::getId, id)
                .set(MenuDO::getTitleEn, titleEn.isEmpty() ? null : titleEn).update();
        }
        evictRoleMenusAfterCommit();
        if (permissionAffecting) {
            this.scheduleMenuPermissionRefresh(id);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = NoAuthPolicyLockTargetResolver.class,
        role = MenuRolePolicyLockTargetResolver.class,
        menu = MenuDeletePolicyLockTargetResolver.class)
    public void delete(List<Long> ids) {
        // 级联删除菜单（包含子菜单），并同步清理角色、套餐与这些菜单的授权关联；
        // 关联表无外键级联约束，不清理会残留指向已删除菜单的孤儿行
        List<Long> menuIdsToDelete = MenuCascadeUtils.resolveCascadingMenuIds(baseMapper, ids);
        AuthPolicyWriteLockContext.requireMenusLocked(menuIdsToDelete);
        // sys_role_menu 按租户隔离，各租户内的受影响角色须在删除前收集，删除后无法反查
        List<Long> cleanupTenantIds = this.listCleanupTenantIds();
        List<Runnable> refreshActions = new ArrayList<>();
        for (Long cleanupTenantId : cleanupTenantIds) {
            TenantUtils.execute(cleanupTenantId, () -> {
                Set<Long> affectedRoleIds =
                    roleMenuService.listRoleIdByMenuIds(menuIdsToDelete);
                AuthPolicyWriteLockContext.requireRolesLocked(affectedRoleIds);
                roleMenuService.deleteByMenuIds(menuIdsToDelete);
                this.scheduleRoleRefreshAction(cleanupTenantId, affectedRoleIds,
                    refreshActions);
            });
        }
        packageMenuApi.deleteByMenuIds(menuIdsToDelete);
        baseMapper.deleteByIds(menuIdsToDelete);
        evictRoleMenusAfterCommit();
        // 在线用户的会话持有权限快照，须在删除生效后重算，否则会话内的已删权限继续生效
        TransactionUtils.afterCommitEach(refreshActions);
    }

    @Override
    public Set<String> listPermissionByUserId(Long userId) {
        return baseMapper.selectPermissionByUserId(userId);
    }

    @Override
    public Map<Long, Set<String>> listPermissionsByUserIds(Collection<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return Collections.emptyMap();
        }
        Map<Long, Set<String>> permissions = new HashMap<>();
        for (UserPermissionDTO dto : baseMapper.selectPermissionsByUserIds(userIds)) {
            permissions.computeIfAbsent(dto.getUserId(), key -> new HashSet<>())
                .add(dto.getPermission());
        }
        return permissions;
    }

    @Override
    @Cacheable(cacheNames = CacheConstants.ROLE_MENU_KEY_PREFIX, key = "#roleId",
        unless = "#result == null")
    public List<MenuResp> listByRoleId(Long roleId) {
        if (SystemConstants.SUPER_ADMIN_ROLE_ID.equals(roleId)) {
            return super.list(new MenuQuery(DisEnableStatusEnum.ENABLE), null);
        }
        List<MenuDO> menus = baseMapper.selectListByRoleId(roleId);
        List<MenuResp> roleMenus = BeanUtil.copyToList(menus, MenuResp.class);
        roleMenus.forEach(super::fill);
        return roleMenus;
    }

    @Override
    public List<Long> listExcludeTenantMenu() {
        Long roleId = roleService.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode());
        List<Long> allMenuIds = CollUtils.mapToList(super.list(), MenuDO::getId);
        List<Long> tenantAdminMenuIds =
            CollUtils.mapToList(baseMapper.selectListByRoleId(roleId), MenuDO::getId);
        return CollUtil.disjunction(allMenuIds, tenantAdminMenuIds).stream().toList();
    }

    // 平台与未启用租户不设套餐上限，以 null 区别于「套餐内无菜单」的空列表
    @SuppressWarnings("java:S1168")
    @Override
    public List<Long> listCurrentTenantMenuIds() {
        if (!TenantContextHolder.isTenantEnabled() || tenantExtensionProperties.isDefaultTenant()) {
            return null;
        }
        // 套餐菜单以租户管理员角色的菜单关联为准，套餐收缩时由 updateTenantMenu 同步该角色
        Long roleId = roleService.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode());
        if (roleId == null) {
            return List.of();
        }
        return CollUtils.mapToList(baseMapper.selectListByRoleId(roleId), MenuDO::getId);
    }

    @Override
    public List<MenuDO> listAncestors(Collection<Long> menuIds) {
        if (CollUtil.isEmpty(menuIds)) {
            return Collections.emptyList();
        }
        return baseMapper.selectAncestorsByIds(menuIds);
    }

    /**
     * 调度菜单权限变更后的受影响角色用户上下文刷新。
     *
     * @param menuId 菜单 ID
     */
    private void scheduleMenuPermissionRefresh(Long menuId) {
        List<Runnable> refreshActions = new ArrayList<>();
        for (Long cleanupTenantId : this.listCleanupTenantIds()) {
            TenantUtils.execute(cleanupTenantId, () -> {
                Set<Long> affectedRoleIds =
                    roleMenuService.listRoleIdByMenuIds(List.of(menuId));
                AuthPolicyWriteLockContext.requireRolesLocked(affectedRoleIds);
                this.scheduleRoleRefreshAction(cleanupTenantId, affectedRoleIds,
                    refreshActions);
            });
        }
        TransactionUtils.afterCommitEach(refreshActions);
    }

    /**
     * 为受影响角色补充会话刷新动作。
     *
     * @param tenantId 租户 ID
     * @param roleIds 角色 ID 集合
     * @param refreshActions 刷新动作列表
     */
    private void scheduleRoleRefreshAction(Long tenantId,
        Collection<Long> roleIds,
        List<Runnable> refreshActions) {
        if (CollUtil.isEmpty(roleIds)) {
            return;
        }
        Map<Long, List<Long>> taskIdsByUser =
            roleService.scheduleRolesUserContextRefresh(roleIds);
        if (CollUtil.isEmpty(taskIdsByUser)) {
            return;
        }
        List<Map.Entry<Long, List<Long>>> entries =
            new ArrayList<>(taskIdsByUser.entrySet());
        for (int start = 0; start < entries.size(); start += USER_CONTEXT_REFRESH_BATCH_SIZE) {
            int end = Math.min(start + USER_CONTEXT_REFRESH_BATCH_SIZE, entries.size());
            Map<Long, List<Long>> batchTasks = new LinkedHashMap<>();
            for (int i = start; i < end; i++) {
                Map.Entry<Long, List<Long>> entry = entries.get(i);
                batchTasks.put(entry.getKey(), entry.getValue());
            }
            List<Long> batchUserIds = List.copyOf(batchTasks.keySet());
            refreshActions.add(() -> TenantUtils.execute(tenantId,
                () -> roleService.refreshUserContexts(batchUserIds, tenantId, batchTasks)));
        }
    }

    /**
     * 在当前事务提交后清理全部角色菜单缓存。
     */
    private void evictRoleMenusAfterCommit() {
        TransactionUtils
            .afterCommit(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
    }

    /**
     * 校验上级菜单存在且不会形成循环引用
     *
     * @param parentId 上级菜单 ID
     * @param id       菜单 ID，新增时为 null
     * @return 上级菜单及更上层祖先菜单 ID 列表
     */
    private List<Long> checkParent(Long parentId, Long id) {
        if (GlobalConstants.ROOT_PARENT_ID.equals(parentId)) {
            return List.of();
        }
        List<MenuDO> chain = this.loadAncestorChain(parentId);
        List<Long> ancestorIds = new ArrayList<>();
        ancestorIds.add(parentId);
        checkNotSelf(id, parentId);
        Set<Long> visited = new HashSet<>();
        visited.add(parentId);
        MenuDO last = collectAncestorChain(chain, id, visited, ancestorIds);
        validateTerminalParent(last, id, visited);
        return ancestorIds;
    }

    /**
     * 加载指定父级菜单的祖先链，缺失时抛出业务异常。
     *
     * @param parentId 父级 ID
     * @return 菜单祖先链
     */
    private List<MenuDO> loadAncestorChain(Long parentId) {
        List<MenuDO> chain = baseMapper.selectAncestorsById(parentId);
        AdminMessages.check(chain == null || chain.isEmpty(), "system.menu.parentUnavailable",
            parentId);
        return chain;
    }

    /**
     * 遍历祖先链收集合法祖先并检测循环与自引用。
     *
     * @param chain 菜单祖先链
     * @param id 当前菜单 ID
     * @param visited 已访问 ID 集合
     * @param ancestorIds 祖先菜单 ID 列表
     * @return 祖先链末端菜单
     */
    private static MenuDO collectAncestorChain(List<MenuDO> chain,
        Long id,
        Set<Long> visited,
        List<Long> ancestorIds) {
        MenuDO last = chain.get(0);
        for (int i = 1; i < chain.size(); i++) {
            MenuDO ancestor = chain.get(i);
            if (!hasId(ancestor)) {
                continue;
            }
            Long currentId = ancestor.getId();
            checkNotSelf(id, currentId);
            AdminMessages.check(!visited.add(currentId), MENU_PARENT_INVALID_MESSAGE, id);
            ancestorIds.add(currentId);
            last = ancestor;
        }
        return last;
    }

    /**
     * 判断菜单对象及其 ID 是否非空。
     *
     * @param menu 菜单信息
     * @return 是否包含有效 ID
     */
    private static boolean hasId(MenuDO menu) {
        return menu != null && menu.getId() != null;
    }

    /**
     * 校验当前菜单不能将自身设为父级。
     *
     * @param id 记录 ID
     * @param menuId 父级菜单 ID
     */
    private static void checkNotSelf(Long id, Long menuId) {
        if (id != null) {
            AdminMessages.check(ObjectUtil.equal(id, menuId), MENU_PARENT_INVALID_MESSAGE, id);
        }
    }

    /**
     * 校验祖先链末端父级，防止形成循环层级。
     *
     * @param last 祖先链末端菜单
     * @param id 记录 ID
     * @param visited 已访问 ID 集合
     */
    private static void validateTerminalParent(MenuDO last, Long id, Set<Long> visited) {
        if (last == null) {
            return;
        }
        Long currentId = last.getParentId();
        if (currentId == null || GlobalConstants.ROOT_PARENT_ID.equals(currentId)) {
            return;
        }
        checkNotSelf(id, currentId);
        AdminMessages.check(visited.contains(currentId), MENU_PARENT_INVALID_MESSAGE, id);
        throw AdminMessages.business("system.menu.parentUnavailable", currentId);
    }

    /**
     * 检查标题是否重复
     *
     * @param title    标题
     * @param parentId 上级 ID
     * @param id       ID
     */
    private void checkTitleRepeat(String title, Long parentId, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(MenuDO::getTitle, title)
            .eq(MenuDO::getParentId, parentId)
            .ne(id != null, MenuDO::getId, id)
            .exists(), "system.menu.titleDuplicate", title);
    }

    /**
     * 检查组件名称是否重复
     *
     * @param name 组件名称
     * @param id   ID
     */
    private void checkNameRepeat(String name, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(MenuDO::getName, name)
            .ne(MenuDO::getType, MenuTypeEnum.BUTTON)
            .ne(id != null, MenuDO::getId, id)
            .exists(), "system.menu.componentDuplicate", name);
    }

    /**
     * 列出菜单删除时需要清理授权关联的租户 ID 列表
     *
     * <p>租户未启用时返回单个 null 元素，表示在当前上下文清理一次；
     * 启用时为全部租户加默认租户（默认租户不在 tenant 表中）。</p>
     *
     * @return 租户 ID 列表，未启用租户时元素为 null
     */
    private List<Long> listCleanupTenantIds() {
        if (!TenantContextHolder.isTenantEnabled()) {
            List<Long> tenantIds = new ArrayList<>(1);
            tenantIds.add(null);
            return tenantIds;
        }
        Set<Long> tenantIds = new LinkedHashSet<>(tenantApi.listAllIds());
        Long defaultTenantId = tenantExtensionProperties.getDefaultTenantId();
        if (defaultTenantId != null) {
            tenantIds.add(defaultTenantId);
        }
        return new ArrayList<>(tenantIds);
    }
}

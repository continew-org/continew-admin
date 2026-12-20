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

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.RoleArgumentPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.RoleAssignPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.RoleUserPolicyLockTargetResolver;
import top.continew.admin.auth.support.AuthPolicyWriteLockWithRecheck;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataRuleDO;
import top.continew.admin.system.model.query.RoleQuery;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.model.req.RoleReq;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.model.resp.role.RoleDetailResp;
import top.continew.admin.system.model.resp.role.RoleResp;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import jakarta.annotation.Resource;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * 角色业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleServiceImpl
    extends BaseServiceImpl<RoleMapper, RoleDO, RoleResp, RoleDetailResp, RoleQuery, RoleReq>
    implements RoleService {

    private static final String ROLE_UNAVAILABLE = "system.role.unavailable";

    @Resource
    private MenuService menuService;
    @Resource
    private DeptService deptService;
    @Resource
    private UserRoleService userRoleService;
    private final RoleMenuService roleMenuService;
    private final RoleDeptService roleDeptService;
    private final RoleDataRuleMapper roleDataRuleMapper;
    private final RoleDataFieldMapper roleDataFieldMapper;

    @Resource
    private UserContextLock userContextLock;
    @Resource
    private RefreshTokenService refreshTokenService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(RoleReq req) {
        this.checkNameRepeat(req.getName(), null);
        String code = req.getCode();
        this.checkCodeRepeat(code, null);
        this.checkCodeReserved(code);
        // 基础新增接口只创建角色资料：数据范围固定为仅本人，且不建立部门关联
        RoleDO role = BeanUtil.copyProperties(req, RoleDO.class);
        role.setIsSystem(false);
        role.setDataScope(DataScopeEnum.SELF);
        role.setDeptCheckStrictly(true);
        role.setMenuCheckStrictly(true);
        baseMapper.insert(role);
        return role.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(RoleReq req, Long id) {
        this.checkNameRepeat(req.getName(), id);
        RoleDO oldRole = this.getById(id);
        AdminMessages.check(oldRole == null, ROLE_UNAVAILABLE);
        AdminMessages.check(ObjectUtil.notEqual(req.getCode(), oldRole.getCode()),
            "system.role.codeImmutable");
        // 数据范围、部门关联不在基础修改接口受理范围，统一走独立数据权限接口，避免普通编辑旁路篡改
        super.update(req, id);
    }

    private void checkCodeReserved(String code) {
        boolean reserved = ObjectUtil.equal(RoleCodeEnum.SUPER_ADMIN.getCode(), code)
            || ObjectUtil.equal(RoleCodeEnum.TENANT_ADMIN.getCode(), code);
        AdminMessages.check(reserved, "system.role.codeReserved", code);
    }

    /**
     * 校验角色可以分配给用户
     *
     * <p>保留编码与内置标记同时判定，避免历史或导入数据中未标记内置的管理员角色被分配。</p>
     *
     * @param role 角色
     */
    private void checkAssignable(RoleDO role) {
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()),
            "system.role.builtInAssign", role.getName());
        AdminMessages.check(ObjectUtil.equal(RoleCodeEnum.SUPER_ADMIN.getCode(), role.getCode()),
            "system.role.superAdminAssignment");
        AdminMessages.check(ObjectUtil.equal(RoleCodeEnum.TENANT_ADMIN.getCode(), role.getCode()),
            "system.role.tenantAdminAssignment");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDataScope(Long roleId,
        DataScopeEnum dataScope,
        List<Long> deptIds,
        Boolean deptCheckStrictly) {
        AdminMessages.check(dataScope == null, "system.role.dataScopeRequired");
        RoleDO role = this.getById(roleId);
        AdminMessages.check(role == null, ROLE_UNAVAILABLE);
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()), "system.role.builtInDataScope",
            role.getName());
        List<Long> normalizedDeptIds = dataScope == DataScopeEnum.CUSTOM
            ? CollUtil.emptyIfNull(deptIds).stream().filter(ObjectUtil::isNotNull).distinct()
                .toList()
            : Collections.emptyList();
        AdminMessages.check(dataScope == DataScopeEnum.CUSTOM && CollUtil
            .isEmpty(normalizedDeptIds), "system.role.customScopeDeptRequired");
        this.checkDeptsAvailable(normalizedDeptIds);
        boolean strict = Boolean.TRUE.equals(deptCheckStrictly);
        boolean dataScopeChanged = ObjectUtil.notEqual(dataScope, role.getDataScope());
        boolean deptCheckStrictlyChanged = ObjectUtil.notEqual(strict, role.getDeptCheckStrictly());
        if (dataScopeChanged || deptCheckStrictlyChanged) {
            baseMapper.lambdaUpdate()
                .set(RoleDO::getDataScope, dataScope)
                .set(RoleDO::getDeptCheckStrictly, strict)
                .eq(RoleDO::getId, roleId)
                .update();
        }
        boolean deptChanged = roleDeptService.add(normalizedDeptIds, roleId);
        if (dataScopeChanged || deptChanged) {
            TransactionUtils.afterCommit(() -> this.updateUserContext(roleId));
        }
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        List<RoleDO> roles = baseMapper.lambdaQuery()
            .select(RoleDO::getName, RoleDO::getIsSystem)
            .in(RoleDO::getId, ids)
            .list();
        Optional<RoleDO> isSystemData = roles.stream().filter(RoleDO::getIsSystem).findFirst();
        AdminMessages.check(isSystemData.isPresent(), "system.role.builtInDelete",
            isSystemData.orElseGet(RoleDO::new)
                .getName());
        AdminMessages.check(userRoleService.isRoleIdExists(ids), "system.role.hasUsers");
        // 删除角色和菜单关联
        roleMenuService.deleteByRoleIds(ids);
        // 删除角色和部门关联
        roleDeptService.deleteByRoleIds(ids);
        // 删除角色数据权限关联
        roleDataRuleMapper.lambdaUpdate().in(RoleDataRuleDO::getRoleId, ids).remove();
        roleDataFieldMapper.lambdaUpdate().in(RoleDataFieldDO::getRoleId, ids).remove();
    }

    @Override
    public void fill(Object obj) {
        super.fill(obj);
        if (obj instanceof RoleDetailResp detail) {
            Long roleId = detail.getId();
            List<MenuResp> menus = menuService.listByRoleId(roleId);
            List<Long> menuIds = CollUtils.mapToList(menus, MenuResp::getId);
            detail.setMenuIds(menuIds);
        }
    }

    @Override
    public List<LabelValueResp> dict(RoleQuery query, SortQuery sortQuery) {
        boolean isTenantAdmin = UserContextHolder.isTenantAdmin();
        query.setExcludeRoleCodes(isTenantAdmin
            ? List.of(RoleCodeEnum.SUPER_ADMIN.getCode())
            : RoleCodeEnum.getSuperRoleCodes());
        return super.dict(query, sortQuery);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = RoleUserPolicyLockTargetResolver.class,
        role = RoleArgumentPolicyLockTargetResolver.class)
    public void updatePermission(Long id, RolePermissionUpdateReq req) {
        RoleDO role = this.getById(id);
        AdminMessages.check(role == null, ROLE_UNAVAILABLE);
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()),
            "system.role.builtInPermissions", role.getName());
        // system:role:updatePermission 是高信任配置权限：可配置套餐内管理权限本身，只校验套餐边界与菜单存在性
        this.checkGrantableMenus(req.getMenuIds());
        // 保存角色和菜单关联
        boolean isSaveMenuSuccess = roleMenuService.add(req.getMenuIds(), id);
        baseMapper.lambdaUpdate()
            .set(RoleDO::getMenuCheckStrictly, req.getMenuCheckStrictly())
            .eq(RoleDO::getId, id)
            .update();
        // 缓存失效与在线会话刷新都等提交成功后再做，回滚不留下提前失效或未落库的权限快照
        if (isSaveMenuSuccess) {
            TransactionUtils.afterCommit(() -> this.evictRoleMenuCacheAndRefreshUsers(id));
        }
    }

    private void evictRoleMenuCacheAndRefreshUsers(Long roleId) {
        RuntimeException cacheFailure = null;
        try {
            CacheUtils.evict(CacheConstants.ROLE_MENU_KEY_PREFIX, roleId);
        } catch (RuntimeException e) {
            cacheFailure = e;
        }
        try {
            this.updateUserContext(roleId);
        } catch (RuntimeException refreshFailure) {
            if (cacheFailure != null) {
                if (cacheFailure != refreshFailure) {
                    cacheFailure.addSuppressed(refreshFailure);
                }
                throw cacheFailure;
            }
            throw refreshFailure;
        }
        if (cacheFailure != null) {
            throw cacheFailure;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = RoleAssignPolicyLockTargetResolver.class,
        role = RoleArgumentPolicyLockTargetResolver.class)
    public void assignToUsers(Long id, List<Long> userIds) {
        RoleDO role = this.getById(id);
        AdminMessages.check(role == null, ROLE_UNAVAILABLE);
        this.checkAssignable(role);
        // 保存用户和角色关联
        userRoleService.assignRoleToUsers(id, userIds);
        List<Long> assignedUserIds = userIds == null
            ? Collections.emptyList()
            : userIds.stream().filter(Objects::nonNull).distinct().toList();
        // 关联落库后仅刷新本次分配的用户，事务回滚时不写入未提交的角色
        TransactionUtils.afterCommit(() -> this.updateUserContexts(assignedUserIds));
    }

    @Override
    public void checkAssignableRoles(Collection<Long> roleIds) {
        Set<Long> distinctRoleIds = CollUtil.isEmpty(roleIds)
            ? Collections.emptySet()
            : new HashSet<>(roleIds);
        if (distinctRoleIds.isEmpty()) {
            return;
        }
        List<RoleDO> roles = this.list(Wrappers.<RoleDO>lambdaQuery()
            .in(RoleDO::getId, distinctRoleIds));
        AdminMessages.check(roles.size() != distinctRoleIds.size(),
            "system.role.assignUnavailable");
        roles.forEach(this::checkAssignable);
    }

    @Override
    public void updateUserContext(Long roleId) {
        this.updateUserContexts(userRoleService.listUserIdByRoleId(roleId));
    }

    private void updateUserContexts(Collection<Long> userIds) {
        List<Long> distinctUserIds = CollUtil.isEmpty(userIds)
            ? Collections.emptyList()
            : userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (distinctUserIds.isEmpty()) {
            return;
        }
        Long currentTenantId = TenantContextHolder.getTenantId();
        RuntimeException aggregateFailure = null;
        for (Long userId : distinctUserIds) {
            try {
                this.refreshUserContext(userId, currentTenantId);
            } catch (RuntimeException firstFailure) {
                log.warn("刷新用户在线会话上下文失败，用户 ID：{}", userId, firstFailure);
                try {
                    this.refreshUserContext(userId, currentTenantId);
                } catch (RuntimeException retryFailure) {
                    log.error("重试刷新用户在线会话上下文仍失败，执行会话失效补偿，用户 ID：{}", userId,
                        retryFailure);
                    if (firstFailure != retryFailure) {
                        firstFailure.addSuppressed(retryFailure);
                    }
                    this.compensateFailedRefresh(userId, retryFailure);
                    if (aggregateFailure == null) {
                        aggregateFailure = firstFailure;
                    } else if (aggregateFailure != firstFailure) {
                        aggregateFailure.addSuppressed(firstFailure);
                    }
                }
            }
        }
        if (aggregateFailure != null) {
            throw aggregateFailure;
        }
    }

    private void refreshUserContext(Long userId, Long currentTenantId) {
        userContextLock.execute(userId, () -> {
            UserContext userContext = UserContextHolder.getContext(userId);
            // 历史越权关联可能残留外租户用户，刷新会话前按租户归属过滤
            if (userContext == null
                || !Objects.equals(currentTenantId, userContext.getTenantId())) {
                return;
            }
            List<Long> roleIds = userRoleService.listRoleIdByUserId(userId);
            List<RoleDO> roles = CollUtil.isEmpty(roleIds)
                ? Collections.emptyList()
                : baseMapper.lambdaQuery()
                    .select(RoleDO::getId, RoleDO::getCode, RoleDO::getDataScope)
                    .in(RoleDO::getId, roleIds)
                    .list();
            Set<RoleContext> roleContexts = CollUtils.mapToSet(roles,
                role -> new RoleContext(role.getId(), role.getCode(), role.getDataScope()));
            Set<String> roleCodes = CollUtils.mapToSet(roles, RoleDO::getCode);
            Set<String> permissions;
            if (roleCodes.contains(RoleCodeEnum.SUPER_ADMIN.getCode())) {
                permissions = CollUtil.newHashSet(SystemConstants.ALL_PERMISSION);
            } else if (CollUtil.isEmpty(roleIds)) {
                permissions = Collections.emptySet();
            } else {
                permissions = menuService.listPermissionByUserId(userId);
            }
            userContext.setRoles(roleContexts);
            userContext.setPermissions(permissions);
            // 目标是他人会话，只写会话不写线程本地，否则当前请求后续会把他人的上下文当作自己的
            UserContextHolder.updateSessionContext(userContext);
        });
    }

    private void compensateFailedRefresh(Long userId, RuntimeException retryFailure) {
        try {
            StpUtil.kickout(userId);
        } catch (RuntimeException e) {
            this.recordCompensationFailure(retryFailure, userId, "踢出在线会话", e);
        }
        try {
            refreshTokenService.revokeByUser(userId);
        } catch (RuntimeException e) {
            this.recordCompensationFailure(retryFailure, userId, "撤销刷新会话", e);
        }
    }

    private void recordCompensationFailure(RuntimeException retryFailure,
        Long userId,
        String action,
        RuntimeException failure) {
        if (retryFailure != failure) {
            retryFailure.addSuppressed(failure);
        }
        log.error("用户在线会话失效补偿失败（{}），用户 ID：{}", action, userId, failure);
    }

    @Override
    public Set<String> listPermissionByUserId(Long userId) {
        Set<String> roleCodes = this.listCodeByUserId(userId);
        // 超级管理员赋予全部权限
        if (roleCodes.contains(RoleCodeEnum.SUPER_ADMIN.getCode())) {
            return CollUtil.newHashSet(SystemConstants.ALL_PERMISSION);
        }
        return menuService.listPermissionByUserId(userId);
    }

    @Override
    public Set<String> listCodeByUserId(Long userId) {
        List<Long> roleIds = userRoleService.listRoleIdByUserId(userId);
        if (CollUtil.isEmpty(roleIds)) {
            return Collections.emptySet();
        }
        List<RoleDO> roles =
            baseMapper.lambdaQuery().select(RoleDO::getCode).in(RoleDO::getId, roleIds).list();
        return CollUtils.mapToSet(roles, RoleDO::getCode);
    }

    @Override
    public Set<RoleContext> listByUserId(Long userId) {
        List<Long> roleIds = userRoleService.listRoleIdByUserId(userId);
        if (CollUtil.isEmpty(roleIds)) {
            return Collections.emptySet();
        }
        List<RoleDO> roles = baseMapper.lambdaQuery()
            .select(RoleDO::getId, RoleDO::getCode, RoleDO::getDataScope)
            .in(RoleDO::getId, roleIds)
            .list();
        return CollUtils.mapToSet(roles,
            role -> new RoleContext(role.getId(), role.getCode(), role.getDataScope()));
    }

    @Override
    public Long getIdByCode(String code) {
        return baseMapper.lambdaQuery().eq(RoleDO::getCode, code).oneOpt().map(RoleDO::getId)
            .orElse(null);
    }

    @Override
    public List<RoleDO> listByNames(List<String> roleNames) {
        if (CollUtil.isEmpty(roleNames)) {
            return Collections.emptyList();
        }
        return this.list(Wrappers.<RoleDO>lambdaQuery().in(RoleDO::getName, roleNames));
    }

    @Override
    public int countByNames(List<String> roleNames) {
        if (CollUtil.isEmpty(roleNames)) {
            return 0;
        }
        return (int) this.count(Wrappers.<RoleDO>lambdaQuery().in(RoleDO::getName, roleNames));
    }

    /**
     * 校验待授予菜单均存在且在当前租户套餐范围内
     *
     * @param menuIds 菜单 ID 集合
     */
    private void checkGrantableMenus(Collection<Long> menuIds) {
        Set<Long> distinctMenuIds = CollUtil.isEmpty(menuIds)
            ? Collections.emptySet()
            : new HashSet<>(menuIds);
        if (distinctMenuIds.isEmpty()) {
            return;
        }
        List<Long> tenantMenuIds = menuService.listCurrentTenantMenuIds();
        if (tenantMenuIds != null) {
            Set<Long> allowed = new HashSet<>(tenantMenuIds);
            AdminMessages.check(distinctMenuIds.stream().anyMatch(id -> !allowed.contains(id)),
                "system.role.menuOutOfPackage");
        }
        List<MenuDO> menus = menuService.listByIds(distinctMenuIds);
        AdminMessages.check(CollUtils.mapToSet(menus, MenuDO::getId).size() != distinctMenuIds
            .size(), "system.role.menuUnavailable");
    }

    /**
     * 校验数据权限部门均存在、未删除且属于当前租户
     *
     * <p>部门查询经租户行级隔离，跨租户 ID 与不存在/已删除 ID 一样查不到；任一缺失整批拒绝。</p>
     *
     * @param deptIds 部门 ID 列表
     */
    private void checkDeptsAvailable(List<Long> deptIds) {
        if (CollUtil.isEmpty(deptIds)) {
            return;
        }
        List<DeptDO> depts = deptService.listByIds(deptIds);
        AdminMessages.check(CollUtils.mapToSet(depts, DeptDO::getId).size() != deptIds.size(),
            "system.role.deptUnavailable");
    }

    /**
     * 检查名称是否重复
     *
     * @param name 名称
     * @param id   ID
     */
    private void checkNameRepeat(String name, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(RoleDO::getName, name)
            .ne(id != null, RoleDO::getId, id)
            .exists(), "system.role.nameDuplicate", name);
    }

    /**
     * 检查编码是否重复
     *
     * @param code 编码
     * @param id   ID
     */
    private void checkCodeRepeat(String code, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(RoleDO::getCode, code)
            .ne(id != null, RoleDO::getId, id)
            .exists(), "system.role.codeDuplicate", code);
    }
}

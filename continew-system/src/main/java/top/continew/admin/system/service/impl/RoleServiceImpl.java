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
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.RoleArgumentPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.RoleAssignPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.RolePermissionMenuPolicyLockTargetResolver;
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
import top.continew.admin.system.enums.SessionRefreshTaskTypeEnum;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataRuleDO;
import top.continew.admin.system.model.entity.user.UserDO;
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
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;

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
    private static final int PENDING_SESSION_REFRESH_BATCH_SIZE = 100;

    @Resource
    private MenuService menuService;
    @Resource
    private DeptService deptService;
    @Resource
    private UserRoleService userRoleService;
    @Resource
    private UserMapper userMapper;
    private final RoleMenuService roleMenuService;
    private final RoleDeptService roleDeptService;
    private final RoleDataRuleMapper roleDataRuleMapper;
    private final RoleDataFieldMapper roleDataFieldMapper;

    @Resource
    private UserContextLock userContextLock;
    @Resource
    private RefreshTokenService refreshTokenService;
    @Resource
    private SessionRefreshTaskManager sessionRefreshTaskManager;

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

    /**
     * 校验角色编码是否属于内置保留编码。
     *
     * @param code 角色编码
     */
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
            List<Long> targetUserIds = normalizeUserIds(userRoleService.listUserIdByRoleId(roleId));
            Long currentTenantId = TenantContextHolder.getTenantId();
            Map<Long, List<Long>> taskIdsByUser =
                normalizeTaskIds(sessionRefreshTaskManager.schedule(targetUserIds,
                    currentTenantId));
            TransactionUtils.afterCommit(() -> this.updateUserContexts(targetUserIds,
                currentTenantId, taskIdsByUser));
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
        role = RoleArgumentPolicyLockTargetResolver.class,
        menu = RolePermissionMenuPolicyLockTargetResolver.class)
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
        // 受影响用户须在事务内持锁快照，提交后再查失败会丢失整批刷新且无法回滚
        List<Long> targetUserIds = isSaveMenuSuccess
            ? normalizeUserIds(userRoleService.listUserIdByRoleId(id))
            : Collections.emptyList();
        Long currentTenantId = TenantContextHolder.getTenantId();
        // 缓存失效与在线会话刷新都等提交成功后再做，回滚不留下提前失效或未落库的权限快照
        if (isSaveMenuSuccess) {
            Map<Long, List<Long>> taskIdsByUser =
                normalizeTaskIds(sessionRefreshTaskManager.schedule(targetUserIds,
                    currentTenantId));
            TransactionUtils.afterCommit(() -> this.evictRoleMenuCacheAndRefreshUsers(id,
                targetUserIds, currentTenantId, taskIdsByUser));
        }
    }

    /**
     * 依次清理角色菜单缓存并刷新受影响用户上下文，合并保存两个阶段的异常。
     *
     * @param roleId 角色 ID
     * @param targetUserIds 目标用户 ID 集合
     * @param currentTenantId 当前租户 ID
     * @param taskIdsByUser 按用户 ID 分组的任务 ID 列表
     */
    private void evictRoleMenuCacheAndRefreshUsers(Long roleId,
        Collection<Long> targetUserIds,
        Long currentTenantId,
        Map<Long, List<Long>> taskIdsByUser) {
        RuntimeException cacheFailure = null;
        try {
            CacheUtils.evict(CacheConstants.ROLE_MENU_KEY_PREFIX, roleId);
        } catch (RuntimeException e) {
            cacheFailure = e;
        }
        try {
            this.updateUserContexts(targetUserIds, currentTenantId, taskIdsByUser);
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
        Long currentTenantId = TenantContextHolder.getTenantId();
        Map<Long, List<Long>> taskIdsByUser =
            normalizeTaskIds(sessionRefreshTaskManager.schedule(assignedUserIds,
                currentTenantId));
        // 关联落库后仅刷新本次分配的用户，事务回滚时不写入未提交的角色
        TransactionUtils.afterCommit(() -> this.updateUserContexts(assignedUserIds,
            currentTenantId, taskIdsByUser));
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

    @Override
    public Map<Long, List<Long>> scheduleUserContextRefresh(Collection<Long> userIds) {
        return normalizeTaskIds(
            sessionRefreshTaskManager.schedule(userIds, TenantContextHolder.getTenantId()));
    }

    @Override
    public Map<Long, List<Long>> scheduleRoleUserContextRefresh(Long roleId) {
        return this.scheduleUserContextRefresh(userRoleService.listUserIdByRoleId(roleId));
    }

    @Override
    public Map<Long, List<Long>> scheduleRolesUserContextRefresh(Collection<Long> roleIds) {
        return this.scheduleUserContextRefresh(userRoleService.listUserIdByRoleIds(roleIds));
    }

    @Override
    public void refreshUserContexts(Collection<Long> userIds,
        Long tenantId,
        Map<Long, List<Long>> taskIdsByUser) {
        this.updateUserContexts(userIds, tenantId, taskIdsByUser);
    }

    /**
     * 在当前租户下刷新指定用户的会话上下文。
     *
     * @param userIds 用户 ID 集合
     */
    private void updateUserContexts(Collection<Long> userIds) {
        this.updateUserContexts(userIds, TenantContextHolder.getTenantId(), Map.of());
    }

    /**
     * 按租户隔离确认用户并批量刷新其会话上下文，失败时执行重试与补偿。
     *
     * @param userIds 用户 ID 集合
     * @param currentTenantId 当前租户 ID
     * @param taskIdsByUser 按用户 ID 分组的任务 ID 列表
     */
    private void updateUserContexts(Collection<Long> userIds,
        Long currentTenantId,
        Map<Long, List<Long>> taskIdsByUser) {
        List<Long> distinctUserIds = normalizeUserIds(userIds);
        if (distinctUserIds.isEmpty()) {
            return;
        }
        Long tenantId = normalizeTenantId(currentTenantId);
        Map<Long, List<Long>> tasks = normalizeTaskIds(taskIdsByUser);
        boolean hasTasks = !tasks.isEmpty();
        SessionRefreshTaskManager.ClaimLease lease = hasTasks
            ? this.claimSessionRefreshTasks(tasks)
            : SessionRefreshTaskManager.ClaimLease.empty();
        List<Long> tenantUserIds = this.filterTenantUsers(distinctUserIds, tenantId);
        this.completeUnconfirmedSessionRefreshTasks(tenantUserIds, lease);
        if (tenantUserIds.isEmpty()) {
            return;
        }
        RuntimeException aggregateFailure = null;
        for (Long userId : tenantUserIds) {
            List<SessionRefreshTaskDO> claimedTasks = lease.tasksForUser(userId);
            if (hasTasks && tasks.containsKey(userId) && claimedTasks.isEmpty()) {
                this.refreshUnclaimedUserContext(userId, tenantId);
                continue;
            }
            aggregateFailure = this.refreshUserWithRetry(userId, tenantId, claimedTasks,
                lease.token(), aggregateFailure);
        }
        if (aggregateFailure != null) {
            throw aggregateFailure;
        }
    }

    /**
     * 在任务已被其他实例认领时直接刷新用户会话快照，失败交由租约重试。
     *
     * @param userId 用户 ID
     * @param tenantId 租户 ID
     */
    private void refreshUnclaimedUserContext(Long userId, Long tenantId) {
        try {
            this.refreshUserContextFresh(userId, tenantId);
        } catch (RuntimeException e) {
            log.warn("会话刷新任务已被其他实例认领，立即刷新最新会话快照失败，交由任务租约重试，用户 ID：{}",
                userId, e);
        }
    }

    /**
     * 认领本次刷新关联的全部任务，无可认领任务时返回空租约。
     *
     * @param taskIdsByUser 按用户 ID 分组的任务 ID 列表
     * @return 任务认领租约
     */
    private SessionRefreshTaskManager.ClaimLease claimSessionRefreshTasks(
        Map<Long, List<Long>> taskIdsByUser) {
        List<Long> allTaskIds = taskIdsByUser.values()
            .stream()
            .flatMap(Collection::stream)
            .distinct()
            .toList();
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claim(allTaskIds);
        return lease == null ? SessionRefreshTaskManager.ClaimLease.empty() : lease;
    }

    /**
     * 将未确认刷新的任务记录为失败并标记需失效补偿。
     *
     * @param confirmedUserIds 已确认刷新的用户 ID 集合
     * @param lease 任务认领租约
     */
    private void completeUnconfirmedSessionRefreshTasks(Collection<Long> confirmedUserIds,
        SessionRefreshTaskManager.ClaimLease lease) {
        if (lease.isEmpty()) {
            return;
        }
        Set<Long> confirmedIds = new HashSet<>(confirmedUserIds);
        List<SessionRefreshTaskDO> unconfirmedTasks = lease.tasks()
            .stream()
            .filter(task -> !confirmedIds.contains(task.getUserId()))
            .toList();
        this.completeSessionRefreshTasks(unconfirmedTasks, lease.token());
    }

    /**
     * 过滤空值并去重用户 ID 列表。
     *
     * @param userIds 用户 ID 集合
     * @return 规范化后的用户 ID 列表
     */
    private static List<Long> normalizeUserIds(Collection<Long> userIds) {
        return CollUtil.isEmpty(userIds)
            ? Collections.emptyList()
            : userIds.stream().filter(Objects::nonNull).distinct().toList();
    }

    /**
     * 按租户归属过滤用户 ID，剔除历史越权或损坏关联。
     *
     * @param userIds 用户 ID 集合
     * @param currentTenantId 当前租户 ID
     * @return 属于当前租户的用户 ID 列表
     */
    private List<Long> filterTenantUsers(List<Long> userIds, Long currentTenantId) {
        // 历史越权关联或损坏会话可能指向外租户用户，刷新与补偿前先按租户隔离表确认归属
        Set<Long> confirmedUserIds = new HashSet<>(
            userMapper.selectIdsByIdsAndTenantId(userIds, normalizeTenantId(currentTenantId)));
        return userIds.stream().filter(confirmedUserIds::contains).toList();
    }

    /**
     * 将空租户 ID 归一为默认租户 0。
     *
     * @param tenantId 租户 ID
     * @return 规范化后的租户 ID
     */
    private static Long normalizeTenantId(Long tenantId) {
        return tenantId == null ? 0L : tenantId;
    }

    /**
     * 清理任务映射中的空用户与空任务列表。
     *
     * @param taskIdsByUser 按用户 ID 分组的任务 ID 列表
     * @return 规范化后的任务映射
     */
    private static Map<Long, List<Long>> normalizeTaskIds(Map<Long, List<Long>> taskIdsByUser) {
        if (taskIdsByUser == null || taskIdsByUser.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> normalized = new HashMap<>(taskIdsByUser.size());
        taskIdsByUser.forEach((userId, taskIds) -> {
            if (userId != null && CollUtil.isNotEmpty(taskIds)) {
                normalized.put(userId, taskIds.stream().filter(Objects::nonNull).distinct()
                    .toList());
            }
        });
        return normalized;
    }

    /**
     * 批量加载用户角色、权限与部门信息，供上下文刷新使用。
     *
     * @param userIds 用户 ID 集合
     * @return 用户上下文刷新批次
     */
    private RefreshBatch loadRefreshBatch(List<Long> userIds) {
        Map<Long, List<Long>> roleIdsByUser = userRoleService.listRoleIdsByUserIds(userIds);
        Map<Long, RoleDO> rolesById = this.loadRolesByIds(roleIdsByUser);
        List<Long> permissionUserIds = new ArrayList<>();
        for (Long userId : userIds) {
            List<Long> roleIds = roleIdsByUser.getOrDefault(userId, Collections.emptyList());
            if (!roleIds.isEmpty() && !isSuperAdminRole(roleIds, rolesById)) {
                permissionUserIds.add(userId);
            }
        }
        Map<Long, Set<String>> permissionsByUser = permissionUserIds.isEmpty()
            ? Collections.emptyMap()
            : menuService.listPermissionsByUserIds(permissionUserIds);
        return new RefreshBatch(roleIdsByUser, rolesById, permissionsByUser);
    }

    /**
     * 按用户角色映射批量查询角色实体。
     *
     * @param roleIdsByUser 按用户 ID 分组的角色 ID 列表
     * @return 按角色 ID 映射的角色实体
     */
    private Map<Long, RoleDO> loadRolesByIds(Map<Long, List<Long>> roleIdsByUser) {
        Set<Long> roleIds = new HashSet<>();
        roleIdsByUser.values().forEach(roleIds::addAll);
        roleIds.remove(null);
        if (roleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<RoleDO> roles = baseMapper.lambdaQuery()
            .select(RoleDO::getId, RoleDO::getCode, RoleDO::getDataScope)
            .in(RoleDO::getId, roleIds)
            .list();
        Map<Long, RoleDO> rolesById = new HashMap<>(roles.size());
        for (RoleDO role : roles) {
            rolesById.putIfAbsent(role.getId(), role);
        }
        return rolesById;
    }

    /**
     * 判断角色 ID 集合中是否包含超级管理员角色。
     *
     * @param roleIds 角色 ID 集合
     * @param rolesById 按角色 ID 映射的角色实体
     * @return 是否包含超级管理员角色
     */
    private static boolean isSuperAdminRole(List<Long> roleIds, Map<Long, RoleDO> rolesById) {
        for (Long roleId : roleIds) {
            RoleDO role = rolesById.get(roleId);
            if (role != null
                && ObjectUtil.equal(RoleCodeEnum.SUPER_ADMIN.getCode(), role.getCode())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 刷新单个用户上下文并在失败时重试，返回聚合异常。
     *
     * @param userId 用户 ID
     * @param currentTenantId 当前租户 ID
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     * @param aggregateFailure 已聚合的异常
     * @return 聚合后的异常，全部成功时为 null
     */
    private RuntimeException refreshUserWithRetry(Long userId,
        Long currentTenantId,
        List<SessionRefreshTaskDO> tasks,
        String claimToken,
        RuntimeException aggregateFailure) {
        try {
            this.refreshUserContextFresh(userId, currentTenantId);
            this.completeSessionRefreshTasks(tasks, claimToken);
            return aggregateFailure;
        } catch (RuntimeException firstFailure) {
            log.warn("刷新用户在线会话上下文失败，用户 ID：{}", userId, firstFailure);
            return this.retryRefreshOrCompensate(userId, currentTenantId, tasks, claimToken,
                firstFailure, aggregateFailure);
        }
    }

    /**
     * 重试刷新用户上下文，再次失败时执行会话失效补偿。
     *
     * @param userId 用户 ID
     * @param currentTenantId 当前租户 ID
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     * @param firstFailure 首次异常
     * @param aggregateFailure 已聚合的异常
     * @return 聚合后的异常
     */
    private RuntimeException retryRefreshOrCompensate(Long userId,
        Long currentTenantId,
        List<SessionRefreshTaskDO> tasks,
        String claimToken,
        RuntimeException firstFailure,
        RuntimeException aggregateFailure) {
        try {
            this.refreshUserContextFresh(userId, currentTenantId);
            this.completeSessionRefreshTasks(tasks, claimToken);
            return aggregateFailure;
        } catch (RuntimeException retryFailure) {
            log.error("重试刷新用户在线会话上下文仍失败，执行会话失效补偿，用户 ID：{}", userId,
                retryFailure);
            addSuppressed(firstFailure, retryFailure);
            this.compensateFailedRefresh(userId, tasks, claimToken, retryFailure);
            return mergeFailure(aggregateFailure, firstFailure);
        }
    }

    /**
     * 合并聚合异常与新失败异常，保留原聚合异常。
     *
     * @param aggregateFailure 已聚合的异常
     * @param failure 失败异常
     * @return 合并后的异常
     */
    private static RuntimeException mergeFailure(RuntimeException aggregateFailure,
        RuntimeException failure) {
        if (aggregateFailure == null) {
            return failure;
        }
        addSuppressed(aggregateFailure, failure);
        return aggregateFailure;
    }

    /**
     * 将失败异常作为附属异常挂到主异常（同一实例时跳过）。
     *
     * @param primary 主异常
     * @param failure 失败异常
     */
    private static void addSuppressed(RuntimeException primary, RuntimeException failure) {
        if (primary != failure) {
            primary.addSuppressed(failure);
        }
    }

    /**
     * 在用户上下文锁内基于最新数据刷新会话快照。
     *
     * @param userId 用户 ID
     * @param currentTenantId 当前租户 ID
     * @return 刷新结果
     */
    private RefreshOutcome refreshUserContextFresh(Long userId, Long currentTenantId) {
        RefreshOutcome[] outcome = {RefreshOutcome.NO_SESSION};
        userContextLock.execute(userId, () -> {
            UserContext userContext = UserContextHolder.getContext(userId);
            if (userContext == null) {
                return;
            }
            if (!Objects.equals(userId, userContext.getId())) {
                throw new IllegalStateException("用户会话上下文归属不一致");
            }
            // 历史越权关联可能残留外租户用户，刷新会话前按租户归属过滤
            if (!Objects.equals(normalizeTenantId(currentTenantId),
                normalizeTenantId(userContext.getTenantId()))) {
                outcome[0] = RefreshOutcome.TENANT_MISMATCH;
                return;
            }
            RefreshBatch freshBatch = this.loadRefreshBatch(List.of(userId));
            UserDO user = userMapper.selectDeptByIdAndTenantId(userId,
                normalizeTenantId(currentTenantId));
            this.applyUserContext(userContext, userId, freshBatch, true,
                user == null ? null : user.getDeptId());
            outcome[0] = RefreshOutcome.REFRESHED;
        });
        return outcome[0];
    }

    /**
     * 将角色、权限与部门信息写入用户上下文。
     *
     * @param userContext 用户上下文
     * @param userId 用户 ID
     * @param refreshBatch 用户上下文刷新批次
     * @param updateDept 是否刷新部门
     * @param deptId 目标部门 ID
     */
    private void applyUserContext(UserContext userContext,
        Long userId,
        RefreshBatch refreshBatch,
        boolean updateDept,
        Long deptId) {
        List<Long> roleIds =
            refreshBatch.roleIdsByUser().getOrDefault(userId, Collections.emptyList());
        List<RoleDO> roles = new ArrayList<>(roleIds.size());
        for (Long roleId : roleIds) {
            RoleDO role = refreshBatch.rolesById().get(roleId);
            if (role != null) {
                roles.add(role);
            }
        }
        Set<RoleContext> roleContexts = CollUtils.mapToSet(roles,
            role -> new RoleContext(role.getId(), role.getCode(), role.getDataScope()));
        Set<String> roleCodes = CollUtils.mapToSet(roles, RoleDO::getCode);
        Set<String> permissions;
        if (roleCodes.contains(RoleCodeEnum.SUPER_ADMIN.getCode())) {
            permissions = CollUtil.newHashSet(SystemConstants.ALL_PERMISSION);
        } else if (CollUtil.isEmpty(roleIds)) {
            permissions = Collections.emptySet();
        } else {
            permissions = new HashSet<>(refreshBatch.permissionsByUser()
                .getOrDefault(userId, Collections.emptySet()));
        }
        userContext.setRoles(roleContexts);
        userContext.setPermissions(permissions);
        if (updateDept) {
            userContext.setDeptId(deptId);
        }
        // 目标是他人会话，只写会话不写线程本地，否则当前请求后续会把他人的上下文当作自己的
        UserContextHolder.updateSessionContext(userContext);
    }

    /**
     * 在用户上下文锁内执行刷新失败补偿，并记录补偿异常。
     *
     * @param userId 用户 ID
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     * @param retryFailure 重试失败异常
     */
    private void compensateFailedRefresh(Long userId,
        List<SessionRefreshTaskDO> tasks,
        String claimToken,
        RuntimeException retryFailure) {
        List<SessionRefreshTaskDO> effectiveTasks = tasks == null ? List.of() : tasks;
        try {
            userContextLock.execute(userId, () -> this.compensateFailedRefreshInLock(userId,
                effectiveTasks, claimToken, retryFailure));
        } catch (RuntimeException e) {
            this.recordCompensationFailure(retryFailure, userId, "获取用户策略锁或准备补偿阶段", e);
            this.recordSessionRefreshTasksFailure(effectiveTasks, claimToken, false);
        }
    }

    /**
     * 标记任务需要补偿，踢出用户并撤销刷新令牌。
     *
     * @param userId 用户 ID
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     * @param retryFailure 重试失败异常
     */
    private void compensateFailedRefreshInLock(Long userId,
        List<SessionRefreshTaskDO> tasks,
        String claimToken,
        RuntimeException retryFailure) {
        if (!tasks.isEmpty()
            && !sessionRefreshTaskManager.markCompensationRequired(tasks, claimToken)) {
            log.warn("会话刷新任务租约已失效或失效补偿阶段写入失败，跳过会话失效补偿，用户 ID：{}", userId);
            return;
        }
        boolean kickoutSucceeded = true;
        try {
            StpUtil.kickout(userId);
        } catch (RuntimeException e) {
            kickoutSucceeded = false;
            this.recordCompensationFailure(retryFailure, userId, "踢出在线会话", e);
        }
        boolean revokeSucceeded = true;
        try {
            refreshTokenService.revokeByUser(userId);
        } catch (RuntimeException e) {
            revokeSucceeded = false;
            this.recordCompensationFailure(retryFailure, userId, "撤销刷新会话", e);
        }
        CompensationResult compensation = new CompensationResult(kickoutSucceeded,
            revokeSucceeded);
        if (compensation.completed()) {
            this.completeSessionRefreshTasks(tasks, claimToken);
        } else {
            this.recordSessionRefreshTasksFailure(tasks, claimToken,
                compensation.requiresRevokeRetry());
        }
    }

    /**
     * 按当前认领令牌将任务标记为完成。
     *
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     */
    private void completeSessionRefreshTasks(Collection<SessionRefreshTaskDO> tasks,
        String claimToken) {
        if (CollUtil.isEmpty(tasks)) {
            return;
        }
        List<Long> taskIds = tasks.stream()
            .map(SessionRefreshTaskDO::getId)
            .filter(Objects::nonNull)
            .distinct()
            .toList();
        if (taskIds.isEmpty()) {
            return;
        }
        try {
            sessionRefreshTaskManager.complete(taskIds, claimToken);
        } catch (RuntimeException e) {
            log.warn("标记会话刷新补偿任务完成失败，任务 ID：{}", taskIds, e);
        }
    }

    /**
     * 逐个记录任务失败状态，单条失败不中断其余任务。
     *
     * @param tasks 会话刷新任务列表
     * @param claimToken 任务认领令牌
     * @param revokeRequired 撤销要求标识
     */
    private void recordSessionRefreshTasksFailure(Collection<SessionRefreshTaskDO> tasks,
        String claimToken,
        boolean revokeRequired) {
        if (CollUtil.isEmpty(tasks)) {
            return;
        }
        for (SessionRefreshTaskDO task : tasks) {
            if (task == null || task.getId() == null) {
                continue;
            }
            try {
                sessionRefreshTaskManager.recordFailure(task, claimToken, revokeRequired);
            } catch (RuntimeException e) {
                log.error("记录会话刷新补偿任务失败次数异常，任务 ID：{}", task.getId(), e);
            }
        }
    }

    /**
     * 重试持久化的会话刷新补偿任务
     */
    @Scheduled(fixedDelay = 30, initialDelay = 30, timeUnit = TimeUnit.SECONDS)
    public void retryPendingSessionRefreshTasks() {
        SessionRefreshTaskManager.ClaimLease lease =
            sessionRefreshTaskManager.claimPending(PENDING_SESSION_REFRESH_BATCH_SIZE);
        if (lease == null || lease.isEmpty()) {
            return;
        }
        for (SessionRefreshTaskDO task : lease.tasks()) {
            this.retryPendingSessionRefreshTaskInTenant(task, lease.token());
        }
    }

    /**
     * 在任务所属租户上下文内重试补偿任务。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     */
    private void retryPendingSessionRefreshTaskInTenant(SessionRefreshTaskDO task,
        String claimToken) {
        Long tenantId = this.resolveTenantId(task);
        try {
            TenantUtils.execute(tenantId,
                () -> this.retryPendingSessionRefreshTask(task, claimToken));
        } catch (RuntimeException e) {
            log.error("重试会话刷新补偿任务失败，任务 ID：{}，用户 ID：{}", task.getId(),
                task.getUserId(), e);
            this.recordSessionRefreshTasksFailure(List.of(task), claimToken, false);
        }
    }

    /**
     * 按任务类型分派重试逻辑（完成、撤销或刷新）。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     */
    private void retryPendingSessionRefreshTask(SessionRefreshTaskDO task, String claimToken) {
        Long tenantId = this.resolveTenantId(task);
        Long userId = task.getUserId();
        if (userId == null) {
            this.completeSessionRefreshTasks(List.of(task), claimToken);
            return;
        }
        if (isRevokeOnly(task)) {
            this.revokeSessionTask(task, claimToken, userId);
            return;
        }
        if (requiresInvalidation(task)
            || task.getTaskType() == SessionRefreshTaskTypeEnum.INVALIDATE) {
            this.invalidateSessionTask(task, claimToken, userId);
            return;
        }
        if (this.filterTenantUsers(List.of(userId), tenantId).isEmpty()) {
            this.completeSessionRefreshTasks(List.of(task), claimToken);
            return;
        }
        try {
            this.refreshAndCompletePending(task, claimToken, userId, tenantId);
        } catch (RuntimeException firstFailure) {
            log.warn("重试刷新用户在线会话上下文失败，用户 ID：{}", userId, firstFailure);
            this.retryPendingRefreshOrCompensate(task, claimToken, tenantId, userId,
                firstFailure);
        }
    }

    /**
     * 在用户锁内撤销刷新令牌并完成任务。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     * @param userId 用户 ID
     */
    private void revokeSessionTask(SessionRefreshTaskDO task, String claimToken, Long userId) {
        try {
            userContextLock.execute(userId, () -> {
                if (!sessionRefreshTaskManager.isClaimed(task.getId(), claimToken)) {
                    return;
                }
                try {
                    refreshTokenService.revokeByUser(userId);
                    this.completeSessionRefreshTasks(List.of(task), claimToken);
                } catch (RuntimeException e) {
                    log.error("补偿撤销用户刷新会话失败，任务 ID：{}，用户 ID：{}", task.getId(), userId,
                        e);
                    this.recordSessionRefreshTasksFailure(List.of(task), claimToken, true);
                }
            });
        } catch (RuntimeException e) {
            log.error("补偿撤销用户刷新会话失败，任务 ID：{}，用户 ID：{}", task.getId(), userId, e);
            this.recordSessionRefreshTasksFailure(List.of(task), claimToken, false);
        }
    }

    /**
     * 在用户锁内踢出用户、撤销刷新令牌并记录失败状态。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     * @param userId 用户 ID
     */
    private void invalidateSessionTask(SessionRefreshTaskDO task,
        String claimToken,
        Long userId) {
        try {
            userContextLock.execute(userId, () -> {
                if (!sessionRefreshTaskManager.isClaimed(task.getId(), claimToken)) {
                    return;
                }
                RuntimeException failure = null;
                boolean kickoutSucceeded = false;
                try {
                    StpUtil.kickout(userId);
                    kickoutSucceeded = true;
                } catch (RuntimeException e) {
                    failure = e;
                }
                boolean revokeSucceeded = false;
                try {
                    refreshTokenService.revokeByUser(userId);
                    revokeSucceeded = true;
                } catch (RuntimeException e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
                if (failure == null) {
                    this.completeSessionRefreshTasks(List.of(task), claimToken);
                    return;
                }
                log.error("补偿缺失用户会话失效失败，任务 ID：{}，用户 ID：{}", task.getId(), userId,
                    failure);
                this.recordSessionRefreshTasksFailure(List.of(task), claimToken,
                    kickoutSucceeded && !revokeSucceeded);
            });
        } catch (RuntimeException e) {
            log.error("补偿缺失用户会话失效失败，任务 ID：{}，用户 ID：{}", task.getId(), userId, e);
            this.recordSessionRefreshTasksFailure(List.of(task), claimToken, false);
        }
    }

    /**
     * 刷新用户上下文并完成当前补偿任务。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     * @param userId 用户 ID
     * @param tenantId 租户 ID
     */
    private void refreshAndCompletePending(SessionRefreshTaskDO task,
        String claimToken,
        Long userId,
        Long tenantId) {
        this.refreshUserContextFresh(userId, tenantId);
        this.completeSessionRefreshTasks(List.of(task), claimToken);
    }

    /**
     * 重试刷新补偿任务，仍失败时执行会话失效补偿。
     *
     * @param task 会话刷新任务
     * @param claimToken 任务认领令牌
     * @param tenantId 租户 ID
     * @param userId 用户 ID
     * @param firstFailure 首次异常
     */
    private void retryPendingRefreshOrCompensate(SessionRefreshTaskDO task,
        String claimToken,
        Long tenantId,
        Long userId,
        RuntimeException firstFailure) {
        try {
            this.refreshAndCompletePending(task, claimToken, userId, tenantId);
        } catch (RuntimeException retryFailure) {
            log.error("补偿会话刷新仍失败，执行会话失效补偿，用户 ID：{}", userId, retryFailure);
            addSuppressed(firstFailure, retryFailure);
            this.compensateFailedRefresh(userId, List.of(task), claimToken, retryFailure);
        }
    }

    /**
     * 判断任务是否仅需撤销刷新令牌。
     *
     * @param task 会话刷新任务
     * @return 是否仅撤销刷新令牌
     */
    private static boolean isRevokeOnly(SessionRefreshTaskDO task) {
        return task != null && Integer.valueOf(1).equals(task.getRevokeRequired());
    }

    /**
     * 判断任务是否要求执行会话失效补偿。
     *
     * @param task 会话刷新任务
     * @return 是否需要会话失效
     */
    private static boolean requiresInvalidation(SessionRefreshTaskDO task) {
        return task != null && Integer.valueOf(2).equals(task.getRevokeRequired());
    }

    /**
     * 解析任务所属租户 ID，空值归一为默认租户。
     *
     * @param task 会话刷新任务
     * @return 任务租户 ID
     */
    private Long resolveTenantId(SessionRefreshTaskDO task) {
        return normalizeTenantId(task.getTenantId());
    }

    /**
     * 记录补偿异常并补充日志上下文。
     *
     * @param retryFailure 重试失败异常
     * @param userId 用户 ID
     * @param action 待执行动作
     * @param failure 失败异常
     */
    private void recordCompensationFailure(RuntimeException retryFailure,
        Long userId,
        String action,
        RuntimeException failure) {
        if (retryFailure != failure) {
            retryFailure.addSuppressed(failure);
        }
        log.error("用户在线会话失效补偿失败（{}），用户 ID：{}", action, userId, failure);
    }

    private enum RefreshOutcome {
        REFRESHED,
        NO_SESSION,
        TENANT_MISMATCH
    }

    private record RefreshBatch(Map<Long, List<Long>> roleIdsByUser,
        Map<Long, RoleDO> rolesById,
        Map<Long, Set<String>> permissionsByUser) {
    }

    private record CompensationResult(boolean kickoutSucceeded, boolean revokeSucceeded) {

        /**
         * 判断踢出与撤销是否均成功。
         *
         * @return 是否全部成功
         */
        boolean completed() {
            return kickoutSucceeded && revokeSucceeded;
        }

        /**
         * 判断踢出成功但刷新令牌撤销失败，需要重试撤销。
         *
         * @return 是否需要重试撤销
         */
        boolean requiresRevokeRetry() {
            return kickoutSucceeded && !revokeSucceeded;
        }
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

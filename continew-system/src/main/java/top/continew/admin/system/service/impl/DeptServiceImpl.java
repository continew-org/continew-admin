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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.DeptUserPolicyLockTargetResolver;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.query.DeptQuery;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.data.enums.DatabaseType;
import top.continew.starter.data.util.MetaUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.sql.DataSource;

/**
 * 部门业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class DeptServiceImpl
    extends BaseServiceImpl<DeptMapper, DeptDO, DeptResp, DeptResp, DeptQuery, DeptReq>
    implements DeptService {

    private static final String MSG_HIERARCHY_CORRUPTED = "system.dept.hierarchyCorrupted";
    private static final String MSG_OUT_OF_SCOPE = "system.dept.outOfScope";
    private static final String MSG_CONTEXT_MISSING = "system.dataPermission.contextMissing";

    private final RoleDeptService roleDeptService;
    private final DataSource dataSource;
    private final DataResourceService dataResourceService;
    @Lazy
    @Resource
    private UserService userService;
    @Lazy
    @Resource
    private OnlineUserService onlineUserService;

    @Override
    public void beforeCreate(DeptReq req) {
        this.checkManageableDepts(Collections.singletonList(req.getParentId()),
            DataResourceConstants.DEPT);
        DeptDO parent = baseMapper.selectByIdForUpdate(req.getParentId());
        AdminMessages.check(parent == null, "system.dept.parentMissing");
        AdminMessages.check(!this.ancestorsEndWith(parent.getAncestors(), parent.getParentId()),
            MSG_HIERARCHY_CORRUPTED);
        this.checkNameRepeat(req.getName(), req.getParentId(), null);
        req.setAncestors("%s,%s".formatted(parent.getAncestors(), parent.getId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(DeptUserPolicyLockTargetResolver.class)
    public void update(DeptReq req, Long id) {
        super.update(req, id);
    }

    @Override
    public void beforeUpdate(DeptReq req, Long id) {
        AdminMessages.check(ObjectUtil.equal(req.getParentId(), id), "system.dept.cycle");
        List<Long> lockIds = Stream.of(id, req.getParentId())
            .filter(Objects::nonNull)
            .distinct()
            .sorted()
            .toList();
        Map<Long, DeptDO> lockedDepts = baseMapper.selectByIdsForUpdate(lockIds)
            .stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        DeptDO oldDept = lockedDepts.get(id);
        AdminMessages.check(oldDept == null, "system.dept.unavailable");
        String oldName = oldDept.getName();
        DisEnableStatusEnum newStatus = req.getStatus();
        Long oldParentId = oldDept.getParentId();
        boolean parentChanged = ObjectUtil.notEqual(req.getParentId(), oldParentId);
        if (Boolean.TRUE.equals(oldDept.getIsSystem())) {
            AdminMessages.check(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, newStatus),
                "system.dept.builtInDisable", oldName);
            AdminMessages.check(ObjectUtil.notEqual(req.getParentId(), oldParentId),
                "system.dept.builtInMove", oldName);
        }
        boolean statusChanged = ObjectUtil.notEqual(newStatus, oldDept.getStatus());
        String newAncestors = null;
        if (parentChanged) {
            DeptDO newParent = lockedDepts.get(req.getParentId());
            AdminMessages.check(newParent == null, "system.dept.parentMissing");
            AdminMessages.check(this.containsDept(newParent.getAncestors(), id),
                "system.dept.cycle");
            AdminMessages.check(!this.ancestorsEndWith(newParent.getAncestors(), newParent
                .getParentId()), MSG_HIERARCHY_CORRUPTED);
            this.assertTargetDomain(List.of(newParent), DataResourceConstants.DEPT);
            newAncestors = "%s,%s".formatted(newParent.getAncestors(), newParent.getId());
        }
        List<DeptDO> lockedDescendants = statusChanged || parentChanged
            ? this.queryDescendants(id, true)
            : Collections.emptyList();
        // 迁移会重写整棵子树，影响集锁定后按同源业务条件整笔复核，任一节点不可见即拒绝
        this.assertObjectScope(this.impactDeptIds(id, lockedDescendants, parentChanged));
        if (statusChanged) {
            long enabledChildrenCount = lockedDescendants.stream()
                .filter(dept -> DisEnableStatusEnum.ENABLE.equals(dept.getStatus()))
                .count();
            AdminMessages.check(DisEnableStatusEnum.DISABLE
                .equals(newStatus) && enabledChildrenCount > 0, "system.dept.disableChildrenFirst",
                oldName);
            DeptDO oldParentDept = baseMapper.selectByIdForUpdate(oldParentId);
            AdminMessages
                .check(DisEnableStatusEnum.ENABLE.equals(newStatus) && (oldParentDept == null
                    || DisEnableStatusEnum.DISABLE.equals(oldParentDept.getStatus())),
                    "system.dept.enableParentsFirst", oldName);
        }
        if (parentChanged) {
            this.updateDescendantsAncestors(lockedDescendants, oldDept, newAncestors);
            req.setAncestors(newAncestors);
        } else {
            // 祖级列表只能由服务端拼接，未移动时置空，避免客户端提交值随属性拷贝落库
            req.setAncestors(null);
        }
        this.checkNameRepeat(req.getName(), req.getParentId(), id);
    }

    @Override
    public void afterUpdate(DeptReq req, DeptDO entity) {
        if (DisEnableStatusEnum.DISABLE.equals(req.getStatus())) {
            // 会话组件自行将失效挂到事务提交后回调；不在这里二次包 afterCommit
            List<Long> userIds = userService.listIdByDeptId(entity.getId());
            userIds.forEach(onlineUserService::kickOut);
        }
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        List<Long> distinctIds = CollUtil.emptyIfNull(ids)
            .stream()
            .filter(Objects::nonNull)
            .distinct()
            .sorted()
            .toList();
        if (distinctIds.isEmpty()) {
            return;
        }
        // 以锁定后的当前行同时完成存在性与同源范围复核，避免锁前过滤结果在等待期间过期
        List<DeptDO> lockedDepts = baseMapper.selectByIdsForUpdate(distinctIds);
        AdminMessages.check(lockedDepts.size() != distinctIds.size(),
            "system.dept.unavailable");
        this.assertObjectScope(distinctIds);
        Optional<DeptDO> isSystemData = lockedDepts.stream()
            .filter(dept -> Boolean.TRUE.equals(dept.getIsSystem()))
            .findFirst();
        AdminMessages.check(isSystemData.isPresent(), "system.dept.builtInDelete",
            isSystemData.orElseGet(DeptDO::new)
                .getName());
        for (Long deptId : distinctIds) {
            AdminMessages.check(!this.queryDescendants(deptId, true).isEmpty(),
                "system.dept.hasChildren");
        }
        AdminMessages.check(userService.countByDeptIds(distinctIds) > 0, "system.dept.hasUsers");
        // 删除角色和部门关联
        roleDeptService.deleteByDeptIds(distinctIds);
    }

    @Override
    public DeptResp get(Long id) {
        if (id == null || baseMapper.selectList(Wrappers.<DeptDO>lambdaQuery()
            .eq(DeptDO::getId, id))
            .isEmpty()) {
            return null;
        }
        return super.get(id);
    }

    @Override
    public List<DeptResp> list(DeptQuery query, SortQuery sortQuery) {
        return this.appendNavigationAncestors(super.list(query, sortQuery));
    }

    @Override
    public List<DeptDO> listChildren(Long id) {
        if (id == null) {
            return Collections.emptyList();
        }
        return this.queryDescendants(id, false);
    }

    @Override
    public List<DeptDO> listByNames(List<String> deptNames) {
        if (CollUtil.isEmpty(deptNames)) {
            return Collections.emptyList();
        }
        return this.list(Wrappers.<DeptDO>lambdaQuery().in(DeptDO::getName, deptNames));
    }

    @Override
    public int countByNames(Set<String> deptNames) {
        if (CollUtil.isEmpty(deptNames)) {
            return 0;
        }
        return (int) this.count(Wrappers.<DeptDO>lambdaQuery().in(DeptDO::getName, deptNames));
    }

    @Override
    public void checkManageableDepts(Collection<Long> deptIds, String resourceKey) {
        if (CollUtil.isEmpty(deptIds)) {
            return;
        }
        Set<Long> distinctDeptIds = deptIds.stream()
            .filter(ObjectUtil::isNotNull)
            .collect(Collectors.toSet());
        if (distinctDeptIds.isEmpty()) {
            return;
        }
        // 与部门删除、禁用、移动共享行锁：用户归属变更先锁定目标部门，再写入归属
        List<DeptDO> lockedDepts = baseMapper.selectByIdsForUpdate(distinctDeptIds);
        AdminMessages.check(lockedDepts.size() != distinctDeptIds.size(),
            "system.dept.unavailable");
        this.assertTargetDomain(lockedDepts, resourceKey);
    }

    /**
     * 汇总迁移操作的对象影响集
     *
     * @param id             被迁移部门 ID
     * @param descendants    已锁定的下级部门
     * @param parentChanged  是否发生上级变更
     * @return 影响集部门 ID
     */
    private Set<Long> impactDeptIds(Long id, List<DeptDO> descendants, boolean parentChanged) {
        Set<Long> impactDeptIds = new HashSet<>();
        impactDeptIds.add(id);
        if (parentChanged) {
            descendants.forEach(dept -> impactDeptIds.add(dept.getId()));
        }
        return impactDeptIds;
    }

    /**
     * 按业务读取同源的范围条件复核对象可见性（调用方须已锁定完整影响集）
     *
     * <p>该查询携带与列表读取相同的资源注解与行锁，在 RR 下为当前读，并复用 Starter
     * 角色范围与数据规则，不依赖锁前的普通查询或事务快照。</p>
     *
     * @param deptIds 影响集部门 ID
     */
    private void assertObjectScope(Collection<Long> deptIds) {
        if (CollUtil.isEmpty(deptIds)) {
            return;
        }
        Set<Long> distinctDeptIds = new HashSet<>(deptIds);
        List<DeptDO> visibleDepts = baseMapper.selectByIdsForUpdateScoped(distinctDeptIds);
        AdminMessages.check(visibleDepts.size() != distinctDeptIds.size(),
            MSG_OUT_OF_SCOPE);
    }

    /**
     * 校验目标部门是否位于当前用户可写入的组织域（调用方须已锁定目标行）
     *
     * <p>组织域只由角色数据范围与所属部门界定；数据规则可扩大读取面，不能扩张写入目标。
     * 目标行来自锁定查询，祖先链与状态均为当前读。</p>
     *
     * @param targets     已锁定的目标部门
     * @param resourceKey 资源标识
     */
    private void assertTargetDomain(Collection<DeptDO> targets, String resourceKey) {
        if (CollUtil.isEmpty(targets)) {
            return;
        }
        this.checkTargetEnabled(targets);
        UserContext userContext = this.requireUserContext();
        if (userContext.isSuperAdmin()) {
            return;
        }
        Set<RoleContext> roles = this.requireAssignedRoles(userContext);
        boolean adminExempt = this.isAdminExempt(resourceKey);
        if (userContext.isTenantAdmin() && adminExempt) {
            return;
        }
        // 未豁免的租户管理员由资源规则决定行可见性，ALL 角色范围不能据此扩张写入目标
        boolean allAllowed = this.hasAllDataScope(roles) && !userContext.isTenantAdmin();
        AdminMessages.check((DataResourceConstants.DEPT.equals(resourceKey) || allAllowed)
            && userContext.getDeptId() == null, MSG_CONTEXT_MISSING);
        if (allAllowed) {
            return;
        }
        Set<Long> targetIds = targets.stream().map(DeptDO::getId).collect(Collectors.toSet());
        Set<Long> allowedDeptIds = this.resolveAllowedDeptIds(userContext, roles, targets,
            targetIds);
        AdminMessages.check(targetIds.stream().anyMatch(targetId -> !allowedDeptIds.contains(
            targetId)), "system.user.deptOutOfScope");
    }

    /**
     * 根据角色数据范围与自定义部门规则计算允许访问的部门 ID。
     *
     * @param userContext 用户上下文
     * @param roles 角色上下文集合
     * @param targets 目标部门列表
     * @param targetIds 目标部门 ID 集合
     * @return 允许访问的部门 ID 集合
     */
    private Set<Long> resolveAllowedDeptIds(UserContext userContext,
        Set<RoleContext> roles,
        Collection<DeptDO> targets,
        Set<Long> targetIds) {
        Set<Long> allowedDeptIds = new HashSet<>();
        Long ownDeptId = userContext.getDeptId();
        for (RoleContext role : roles) {
            this.addRoleDeptScope(allowedDeptIds, role.getDataScope(), ownDeptId, targets);
        }
        Set<Long> customRoleIds = roles.stream()
            .filter(role -> DataScopeEnum.CUSTOM.equals(role.getDataScope()))
            .map(RoleContext::getId)
            .collect(Collectors.toSet());
        if (CollUtil.isNotEmpty(customRoleIds)) {
            // 锁定关联行：并发移除自定义范围时，目标校验立即感知而非读取旧快照
            allowedDeptIds.addAll(roleDeptService.listDeptIdByRoleIdsForUpdate(customRoleIds,
                targetIds));
        }
        return allowedDeptIds;
    }

    /**
     * 将单个角色的数据范围解析为允许部门集合并累加。
     *
     * @param allowedDeptIds 允许访问的部门 ID 集合
     * @param dataScope 数据范围
     * @param ownDeptId 当前用户所属部门 ID
     * @param targets 目标部门列表
     */
    private void addRoleDeptScope(Set<Long> allowedDeptIds,
        DataScopeEnum dataScope,
        Long ownDeptId,
        Collection<DeptDO> targets) {
        if (DataScopeEnum.DEPT.equals(dataScope) || DataScopeEnum.SELF.equals(dataScope)) {
            this.addOwnDept(allowedDeptIds, ownDeptId);
        } else if (DataScopeEnum.DEPT_AND_CHILD.equals(dataScope) && ownDeptId != null) {
            allowedDeptIds.add(ownDeptId);
            for (DeptDO target : targets) {
                if (this.isWithinAncestors(target.getAncestors(), ownDeptId)) {
                    allowedDeptIds.add(target.getId());
                }
            }
        }
    }

    /**
     * 校验目标部门均处于启用状态。
     *
     * @param targets 目标部门列表
     */
    private void checkTargetEnabled(Collection<DeptDO> targets) {
        AdminMessages.check(targets.stream()
            .anyMatch(target -> DisEnableStatusEnum.DISABLE.equals(target.getStatus())),
            "system.dept.targetDisabled");
    }

    @Override
    public List<DeptResp> listManageableDeptTree(String resourceKey) {
        UserContext userContext = this.requireUserContext();
        if (userContext.isSuperAdmin()) {
            return this.buildDeptTree(null);
        }
        Set<RoleContext> roles = this.requireAssignedRoles(userContext);
        boolean adminExempt = this.isAdminExempt(resourceKey);
        if (userContext.isTenantAdmin() && adminExempt) {
            return this.buildDeptTree(null);
        }
        boolean allAllowed = this.hasAllDataScope(roles) && !userContext.isTenantAdmin();
        AdminMessages.check((DataResourceConstants.DEPT.equals(resourceKey) || allAllowed)
            && userContext.getDeptId() == null, MSG_CONTEXT_MISSING);
        if (allAllowed) {
            return this.buildDeptTree(null);
        }
        return this.buildDeptTree(this.listManageableDeptIds(userContext, roles));
    }

    @Override
    public List<DeptResp> listTenantDeptTree() {
        return this.buildDeptTree(null);
    }

    /**
     * 汇总当前用户可管理的部门集合
     *
     * @param userContext 用户上下文
     * @param roles       用户角色
     * @return 可管理的部门 ID 集合
     */
    private Set<Long> listManageableDeptIds(UserContext userContext, Set<RoleContext> roles) {
        Long ownDeptId = userContext.getDeptId();
        Set<Long> manageableDeptIds = new HashSet<>();
        Set<Long> childDeptIds = null;
        for (RoleContext role : roles) {
            DataScopeEnum dataScope = role.getDataScope();
            if (dataScope == null) {
                continue;
            }
            switch (dataScope) {
                case DEPT, SELF -> this.addOwnDept(manageableDeptIds, ownDeptId);
                case DEPT_AND_CHILD -> {
                    this.addOwnDept(manageableDeptIds, ownDeptId);
                    if (childDeptIds == null && ownDeptId != null) {
                        childDeptIds =
                            CollUtils.mapToSet(this.listChildren(ownDeptId), DeptDO::getId);
                    }
                    manageableDeptIds.addAll(CollUtil.emptyIfNull(childDeptIds));
                }
                default -> {
                    // CUSTOM 统一批量查询，ALL 已在调用方提前放行，其余取值没有额外部门
                }
            }
        }
        Set<Long> customRoleIds = roles.stream()
            .filter(role -> DataScopeEnum.CUSTOM.equals(role.getDataScope()))
            .map(RoleContext::getId)
            .collect(Collectors.toSet());
        if (CollUtil.isNotEmpty(customRoleIds)) {
            manageableDeptIds.addAll(roleDeptService.listDeptIdByRoleIds(customRoleIds));
        }
        return manageableDeptIds;
    }

    /**
     * 加入用户所属部门
     *
     * @param deptIds   部门 ID 集合
     * @param ownDeptId 用户所属部门 ID
     */
    private void addOwnDept(Set<Long> deptIds, Long ownDeptId) {
        if (ownDeptId != null) {
            deptIds.add(ownDeptId);
        }
    }

    /**
     * 获取登录身份，缺失时失败关闭
     *
     * @return 用户上下文
     */
    private UserContext requireUserContext() {
        UserContext userContext = UserContextHolder.getContext();
        AdminMessages.check(userContext == null || userContext.getId() == null,
            MSG_CONTEXT_MISSING);
        return userContext;
    }

    /**
     * 获取完整角色上下文，缺失时失败关闭
     *
     * @param userContext 用户上下文
     * @return 用户角色
     */
    private Set<RoleContext> requireAssignedRoles(UserContext userContext) {
        Set<RoleContext> roles = CollUtil.emptyIfNull(userContext.getRoles());
        AdminMessages.check(roles.stream()
            .anyMatch(role -> role == null || role.getDataScope() == null),
            MSG_CONTEXT_MISSING);
        AdminMessages.check(roles.isEmpty(), "system.user.deptOutOfScope");
        return roles;
    }

    /**
     * 判断角色集合中是否存在全部数据范围。
     *
     * @param roles 角色上下文集合
     * @return 是否包含全部数据范围
     */
    private boolean hasAllDataScope(Set<RoleContext> roles) {
        return roles.stream().anyMatch(role -> DataScopeEnum.ALL.equals(role.getDataScope()));
    }

    /**
     * 判断指定资源是否允许租户管理员豁免组织范围
     *
     * @param resourceKey 资源标识
     * @return 是否豁免
     */
    private boolean isAdminExempt(String resourceKey) {
        DataResourceDO resource = dataResourceService.getByKey(resourceKey);
        AdminMessages.check(resource == null, "system.dataResource.unavailable", resourceKey);
        return Boolean.TRUE.equals(resource.getAdminExempt());
    }

    /**
     * 判断祖级列表中是否包含指定部门
     *
     * @param ancestors 祖级列表
     * @param deptId    部门 ID
     * @return 是否包含
     */
    private boolean containsDept(String ancestors, Long deptId) {
        if (ancestors == null || deptId == null) {
            return false;
        }
        for (String segment : ancestors.split(",")) {
            if (segment.isBlank()) {
                continue;
            }
            try {
                if (Long.parseLong(segment) == deptId) {
                    return true;
                }
            } catch (NumberFormatException e) {
                // 祖级路径损坏时不据此放行结构变更
                return true;
            }
        }
        return false;
    }

    /**
     * 判断祖级列表中是否包含指定部门，路径损坏时拒绝
     *
     * @param ancestors 祖级列表
     * @param deptId    部门 ID
     * @return 是否包含
     */
    private boolean isWithinAncestors(String ancestors, Long deptId) {
        if (ancestors == null || deptId == null) {
            return false;
        }
        for (String segment : ancestors.split(",")) {
            if (segment.isBlank()) {
                continue;
            }
            try {
                if (Long.parseLong(segment) == deptId) {
                    return true;
                }
            } catch (NumberFormatException e) {
                throw AdminMessages.business(MSG_HIERARCHY_CORRUPTED);
            }
        }
        return false;
    }

    /**
     * 判断祖级列表末段是否等于上级 ID
     *
     * @param ancestors 祖级列表
     * @param parentId  上级 ID
     * @return 是否一致
     */
    private boolean ancestorsEndWith(String ancestors, Long parentId) {
        if (ancestors == null || ancestors.isBlank() || parentId == null) {
            return false;
        }
        int lastComma = ancestors.lastIndexOf(',');
        String lastSegment = lastComma < 0 ? ancestors : ancestors.substring(lastComma + 1);
        return String.valueOf(parentId).equals(lastSegment);
    }

    /**
     * 为已过滤的部门补全最小导航祖先
     *
     * @param scopedDepts 业务范围内的部门
     * @return 含导航祖先的部门列表
     */
    private List<DeptResp> appendNavigationAncestors(List<DeptResp> scopedDepts) {
        if (CollUtil.isEmpty(scopedDepts)) {
            return scopedDepts;
        }
        Set<Long> presentIds =
            scopedDepts.stream().map(DeptResp::getId).collect(Collectors.toSet());
        Map<Long, DeptDO> scopedEntities = baseMapper.selectByIdsInternal(presentIds)
            .stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        Set<Long> navigationIds = new LinkedHashSet<>();
        for (DeptResp dept : scopedDepts) {
            DeptDO entity = scopedEntities.get(dept.getId());
            if (entity == null) {
                continue;
            }
            this.collectAncestorIds(entity.getAncestors(), navigationIds);
        }
        navigationIds.removeAll(presentIds);
        if (navigationIds.isEmpty()) {
            return scopedDepts;
        }
        Map<Long, DeptDO> navigationDepts = baseMapper.selectByIdsInternal(navigationIds)
            .stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        List<DeptResp> result = new ArrayList<>(scopedDepts.size() + navigationIds.size());
        result.addAll(scopedDepts);
        for (Long deptId : navigationIds) {
            DeptDO navigationDept = navigationDepts.get(deptId);
            if (navigationDept != null) {
                result.add(this.toNavigationResp(navigationDept));
            }
        }
        return result;
    }

    /**
     * 将部门实体转换为仅导航的部门响应。
     *
     * @param dept 部门实体
     * @return 仅导航部门响应
     */
    private DeptResp toNavigationResp(DeptDO dept) {
        DeptResp resp = new DeptResp();
        resp.setId(dept.getId());
        resp.setParentId(dept.getParentId());
        resp.setName(dept.getName());
        resp.setNavigationOnly(true);
        return resp;
    }

    /**
     * 将部门实体转换为完整部门响应。
     *
     * @param dept 部门实体
     * @return 部门响应
     */
    private DeptResp toDeptResp(DeptDO dept) {
        DeptResp resp = new DeptResp();
        resp.setId(dept.getId());
        resp.setParentId(dept.getParentId());
        resp.setName(dept.getName());
        resp.setStatus(dept.getStatus());
        resp.setSort(dept.getSort());
        resp.setIsSystem(dept.getIsSystem());
        resp.setDescription(dept.getDescription());
        return resp;
    }

    /**
     * 构建部门树
     *
     * @param allowedDeptIds 允许选择的部门 ID；为 null 表示当前租户全部部门
     * @return 部门树
     */
    private List<DeptResp> buildDeptTree(Set<Long> allowedDeptIds) {
        Map<Long, DeptDO> deptMap = this.loadDeptMap(allowedDeptIds);
        if (CollUtil.isEmpty(deptMap)) {
            return Collections.emptyList();
        }
        Map<Long, DeptResp> nodes = this.toDeptTreeNodes(deptMap, allowedDeptIds);
        List<DeptResp> roots = this.linkDeptTreeNodes(nodes);
        this.sortDeptTree(roots);
        return roots;
    }

    /**
     * 加载允许范围内部门及其祖先的实体映射。
     *
     * @param allowedDeptIds 允许访问的部门 ID 集合
     * @return 按部门 ID 映射的部门实体
     */
    private Map<Long, DeptDO> loadDeptMap(Set<Long> allowedDeptIds) {
        if (allowedDeptIds == null) {
            return baseMapper.selectAllInternal()
                .stream()
                .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        }
        return this.loadDeptsWithAncestors(allowedDeptIds);
    }

    /**
     * 将部门实体映射转换为树节点，范围外节点标记为仅导航。
     *
     * @param deptMap 按部门 ID 映射的部门实体
     * @param allowedDeptIds 允许访问的部门 ID 集合
     * @return 部门树节点映射
     */
    private Map<Long, DeptResp> toDeptTreeNodes(Map<Long, DeptDO> deptMap,
        Set<Long> allowedDeptIds) {
        Map<Long, DeptResp> nodes = new LinkedHashMap<>();
        for (DeptDO dept : deptMap.values()) {
            boolean navigationOnly = allowedDeptIds != null && !allowedDeptIds.contains(dept
                .getId());
            nodes.put(dept.getId(), navigationOnly
                ? this.toNavigationResp(dept)
                : this.toDeptResp(dept));
        }
        return nodes;
    }

    /**
     * 按父级关系链接部门树节点并返回根节点列表。
     *
     * @param nodes 部门节点映射
     * @return 部门树根节点列表
     */
    private List<DeptResp> linkDeptTreeNodes(Map<Long, DeptResp> nodes) {
        List<DeptResp> roots = new ArrayList<>();
        for (DeptResp node : nodes.values()) {
            DeptResp parent = node.getParentId() == null ? null : nodes.get(node.getParentId());
            if (parent == null) {
                roots.add(node);
            } else {
                if (parent.getChildren() == null) {
                    parent.setChildren(new ArrayList<>());
                }
                parent.getChildren().add(node);
            }
        }
        return roots;
    }

    /**
     * 按给定部门加载自身与祖级节点
     *
     * @param deptIds 部门 ID
     * @return 部门及祖级节点映射
     */
    private Map<Long, DeptDO> loadDeptsWithAncestors(Collection<Long> deptIds) {
        Map<Long, DeptDO> deptMap = new LinkedHashMap<>();
        if (CollUtil.isEmpty(deptIds)) {
            return deptMap;
        }
        for (DeptDO dept : baseMapper.selectByIdsInternal(deptIds)) {
            deptMap.put(dept.getId(), dept);
        }
        Set<Long> ancestorIds = new LinkedHashSet<>();
        for (DeptDO dept : deptMap.values()) {
            this.collectAncestorIds(dept.getAncestors(), ancestorIds);
        }
        ancestorIds.removeAll(deptMap.keySet());
        if (CollUtil.isNotEmpty(ancestorIds)) {
            for (DeptDO dept : baseMapper.selectByIdsInternal(ancestorIds)) {
                deptMap.put(dept.getId(), dept);
            }
        }
        return deptMap;
    }

    /**
     * 解析逗号分隔的祖先 ID 串并写入目标集合，忽略损坏片段。
     *
     * @param ancestors 逗号分隔的祖先 ID 串
     * @param target 目标 ID 集合
     */
    private void collectAncestorIds(String ancestors, Set<Long> target) {
        if (ancestors == null) {
            return;
        }
        for (String segment : ancestors.split(",")) {
            if (segment.isBlank()) {
                continue;
            }
            try {
                Long ancestorId = Long.parseLong(segment);
                if (ancestorId > 0) {
                    target.add(ancestorId);
                }
            } catch (NumberFormatException e) {
                // 忽略损坏的祖级路径，不扩大导航节点
            }
        }
    }

    /**
     * 按排序值与 ID 递归排列部门树节点。
     *
     * @param nodes 部门节点映射
     */
    private void sortDeptTree(List<DeptResp> nodes) {
        nodes.sort(Comparator.comparing(DeptResp::getSort, Comparator.nullsLast(Integer::compareTo))
            .thenComparing(DeptResp::getId));
        if (nodes.isEmpty()) {
            return;
        }
        for (DeptResp node : nodes) {
            if (CollUtil.isNotEmpty(node.getChildren())) {
                this.sortDeptTree(node.getChildren());
            }
        }
    }

    /**
     * 检查名称是否重复
     *
     * @param name     名称
     * @param parentId 上级 ID
     * @param id       ID
     */
    private void checkNameRepeat(String name, Long parentId, Long id) {
        AdminMessages.check(baseMapper.countByName(name, parentId, id) > 0,
            "system.dept.nameDuplicate", name);
    }

    /**
     * 更新已锁定子部门的祖级列表
     *
     * <p>先校验被迁移部门与全部下级的祖级路径均可边界匹配，任一损坏都在写入前拒绝
     * 整笔操作，避免半迁移的层级残留。</p>
     *
     * @param lockedChildren 已锁定并完成范围校验的子部门
     * @param movedDept      已锁定的被迁移部门
     * @param newAncestors   新祖级列表
     */
    private void updateDescendantsAncestors(List<DeptDO> lockedChildren,
        DeptDO movedDept,
        String newAncestors) {
        AdminMessages.check(!this.ancestorsEndWith(movedDept.getAncestors(), movedDept
            .getParentId()), MSG_HIERARCHY_CORRUPTED);
        if (CollUtil.isEmpty(lockedChildren)) {
            return;
        }
        String oldPrefix = movedDept.getAncestors() + "," + movedDept.getId();
        String newPrefix = newAncestors + "," + movedDept.getId();
        List<DeptDO> updatedDepts = new ArrayList<>(lockedChildren.size());
        for (DeptDO child : lockedChildren) {
            AdminMessages.check(!this.ancestorPathValid(child.getAncestors(), oldPrefix, child
                .getParentId()), MSG_HIERARCHY_CORRUPTED);
            DeptDO dept = new DeptDO();
            dept.setId(child.getId());
            dept.setAncestors(newPrefix + child.getAncestors().substring(oldPrefix.length()));
            updatedDepts.add(dept);
        }
        baseMapper.updateById(updatedDepts);
    }

    /**
     * 判断下级祖级列表是否完整位于原前缀之下且末段等于其上级
     *
     * @param ancestors    下级祖级列表
     * @param oldPrefix    被迁移部门的原祖级前缀
     * @param parentId     下级当前上级 ID
     * @return 是否有效
     */
    private boolean ancestorPathValid(String ancestors, String oldPrefix, Long parentId) {
        if (!this.ancestorsEndWith(ancestors, parentId)) {
            return false;
        }
        return ancestors.equals(oldPrefix) || ancestors.startsWith(oldPrefix + ",");
    }

    /**
     * 查询完整下级部门，可按需加行锁
     *
     * @param id       部门 ID
     * @param forUpdate 是否加行锁
     * @return 下级部门列表
     */
    private List<DeptDO> queryDescendants(Long id, boolean forUpdate) {
        DatabaseType databaseType =
            MetaUtils.getDatabaseTypeOrDefault(dataSource, DatabaseType.MYSQL);
        if (DatabaseType.POSTGRE_SQL.equals(databaseType)) {
            return forUpdate
                ? baseMapper.selectDescendantsPostgresqlForUpdate(id)
                : baseMapper.selectDescendantsPostgresql(id);
        }
        return forUpdate
            ? baseMapper.selectDescendantsMysqlForUpdate(id)
            : baseMapper.selectDescendantsMysql(id);
    }
}

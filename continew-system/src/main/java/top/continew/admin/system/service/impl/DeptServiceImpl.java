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
import top.continew.admin.common.util.TransactionUtils;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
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
        this.checkManageableDepts(List.of(req.getParentId()), DataResourceConstants.DEPT);
        DeptDO parent = baseMapper.selectByIdForUpdate(req.getParentId());
        AdminMessages.check(parent == null, "system.dept.parentMissing");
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
        // 对象范围决定能否操作已有部门，数据规则可额外放行，但不扩大目标组织域
        boolean visible = !baseMapper.selectList(Wrappers.<DeptDO>lambdaQuery()
            .eq(DeptDO::getId, id)).isEmpty();
        AdminMessages.check(!visible, "system.dept.outOfScope");
        AdminMessages.check(ObjectUtil.equal(req.getParentId(), id), "system.dept.cycle");
        List<Long> lockIds = new ArrayList<>(List.of(id, req.getParentId()));
        lockIds = lockIds.stream().filter(Objects::nonNull).distinct().sorted().toList();
        Map<Long, DeptDO> lockedDepts = baseMapper.selectByIdsForUpdate(lockIds)
            .stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        DeptDO oldDept = lockedDepts.get(id);
        AdminMessages.check(oldDept == null, "system.dept.outOfScope");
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
        if (ObjectUtil.notEqual(newStatus, oldDept.getStatus())) {
            // 锁定完整子树，避免检查通过后并发新增启用中的下级
            List<DeptDO> children = this.queryDescendants(id, true);
            long enabledChildrenCount = children.stream()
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
            this.checkManageableDepts(List.of(req.getParentId()), DataResourceConstants.DEPT);
            DeptDO newParent = lockedDepts.get(req.getParentId());
            AdminMessages.check(newParent == null, "system.dept.parentMissing");
            AdminMessages.check(this.containsDept(newParent.getAncestors(), id),
                "system.dept.cycle");
            String newAncestors = "%s,%s".formatted(newParent.getAncestors(), newParent.getId());
            this.updateDescendantsAncestors(id, oldDept.getAncestors(), newAncestors);
            req.setAncestors(newAncestors);
        }
        this.checkNameRepeat(req.getName(), req.getParentId(), id);
    }

    @Override
    public void afterUpdate(DeptReq req, DeptDO entity) {
        if (DisEnableStatusEnum.DISABLE.equals(req.getStatus())) {
            // 部门禁用后，直属用户的 Access/Refresh Session 必须立即失效；事务回滚则不刷新
            List<Long> userIds = userService.listIdByDeptId(entity.getId());
            TransactionUtils.afterCommit(() -> userIds.forEach(onlineUserService::kickOut));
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
        List<DeptDO> visibleDepts = baseMapper.selectList(Wrappers.<DeptDO>lambdaQuery()
            .in(DeptDO::getId, distinctIds));
        AdminMessages.check(visibleDepts.size() != distinctIds.size(), "system.dept.outOfScope");
        Optional<DeptDO> isSystemData = visibleDepts.stream()
            .filter(dept -> Boolean.TRUE.equals(dept.getIsSystem()))
            .findFirst();
        AdminMessages.check(isSystemData.isPresent(), "system.dept.builtInDelete",
            isSystemData.orElseGet(DeptDO::new)
                .getName());
        List<DeptDO> lockedDepts = baseMapper.selectByIdsForUpdate(distinctIds);
        AdminMessages.check(lockedDepts.size() != distinctIds.size(), "system.dept.outOfScope");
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
        AdminMessages.check(this.listByIds(distinctDeptIds).size() != distinctDeptIds.size(),
            "system.dept.unavailable");
        UserContext userContext = this.requireUserContext();
        if (userContext.isSuperAdmin()) {
            return;
        }
        Set<RoleContext> roles = this.requireAssignedRoles(userContext);
        if (userContext.isTenantAdmin() && this.isAdminExempt(resourceKey)) {
            return;
        }
        if (this.hasAllDataScope(roles)) {
            return;
        }
        Set<Long> manageableDeptIds = this.listManageableDeptIds(userContext, roles);
        AdminMessages.check(
            distinctDeptIds.stream().anyMatch(id -> !manageableDeptIds.contains(id)),
            "system.user.deptOutOfScope");
    }

    @Override
    public List<DeptResp> listManageableDeptTree(String resourceKey) {
        UserContext userContext = this.requireUserContext();
        if (userContext.isSuperAdmin()) {
            return this.buildDeptTree(null);
        }
        Set<RoleContext> roles = this.requireAssignedRoles(userContext);
        if ((userContext.isTenantAdmin() && this.isAdminExempt(resourceKey))
            || this.hasAllDataScope(roles)) {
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
            "system.dataPermission.contextMissing");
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
            "system.dataPermission.contextMissing");
        AdminMessages.check(roles.isEmpty(), "system.user.deptOutOfScope");
        return roles;
    }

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
     * 为已过滤的部门补全最小导航祖先
     *
     * @param scopedDepts 业务范围内的部门
     * @return 含导航祖先的部门列表
     */
    private List<DeptResp> appendNavigationAncestors(List<DeptResp> scopedDepts) {
        if (CollUtil.isEmpty(scopedDepts)) {
            return scopedDepts;
        }
        Map<Long, DeptDO> allDepts = baseMapper.selectAllInternal()
            .stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        Set<Long> presentIds =
            scopedDepts.stream().map(DeptResp::getId).collect(Collectors.toSet());
        Set<Long> navigationIds = new LinkedHashSet<>();
        for (DeptResp dept : scopedDepts) {
            DeptDO entity = allDepts.get(dept.getId());
            if (entity == null || entity.getAncestors() == null) {
                continue;
            }
            for (String segment : entity.getAncestors().split(",")) {
                if (segment.isBlank()) {
                    continue;
                }
                try {
                    Long ancestorId = Long.parseLong(segment);
                    if (ancestorId > 0 && !presentIds.contains(ancestorId)) {
                        navigationIds.add(ancestorId);
                    }
                } catch (NumberFormatException e) {
                    // 忽略损坏的祖级路径，不扩大导航节点
                }
            }
        }
        if (navigationIds.isEmpty()) {
            return scopedDepts;
        }
        List<DeptResp> result = new ArrayList<>(scopedDepts.size() + navigationIds.size());
        result.addAll(scopedDepts);
        for (Long deptId : navigationIds) {
            DeptDO navigationDept = allDepts.get(deptId);
            if (navigationDept != null) {
                result.add(this.toNavigationResp(navigationDept));
            }
        }
        return result;
    }

    private DeptResp toNavigationResp(DeptDO dept) {
        DeptResp resp = new DeptResp();
        resp.setId(dept.getId());
        resp.setParentId(dept.getParentId());
        resp.setName(dept.getName());
        resp.setNavigationOnly(true);
        return resp;
    }

    /**
     * 构建部门树
     *
     * @param allowedDeptIds 允许选择的部门 ID；为 null 表示当前租户全部部门
     * @return 部门树
     */
    private List<DeptResp> buildDeptTree(Set<Long> allowedDeptIds) {
        List<DeptDO> allDepts = baseMapper.selectAllInternal();
        if (CollUtil.isEmpty(allDepts)) {
            return Collections.emptyList();
        }
        Map<Long, DeptDO> deptMap = allDepts.stream()
            .collect(Collectors.toMap(DeptDO::getId, Function.identity()));
        Set<Long> includedIds = new HashSet<>();
        if (allowedDeptIds == null) {
            includedIds.addAll(deptMap.keySet());
        } else {
            includedIds.addAll(allowedDeptIds);
            for (Long allowedId : allowedDeptIds) {
                DeptDO dept = deptMap.get(allowedId);
                if (dept == null || dept.getAncestors() == null) {
                    continue;
                }
                for (String segment : dept.getAncestors().split(",")) {
                    if (segment.isBlank()) {
                        continue;
                    }
                    try {
                        Long ancestorId = Long.parseLong(segment);
                        if (ancestorId > 0) {
                            includedIds.add(ancestorId);
                        }
                    } catch (NumberFormatException e) {
                        // 忽略损坏的祖级路径
                    }
                }
            }
        }
        Map<Long, DeptResp> nodes = new LinkedHashMap<>();
        for (DeptDO dept : allDepts) {
            if (!includedIds.contains(dept.getId())) {
                continue;
            }
            boolean navigationOnly =
                allowedDeptIds != null && !allowedDeptIds.contains(dept.getId());
            DeptResp resp = new DeptResp();
            resp.setId(dept.getId());
            resp.setParentId(dept.getParentId());
            resp.setName(dept.getName());
            resp.setStatus(dept.getStatus());
            resp.setSort(dept.getSort());
            resp.setIsSystem(dept.getIsSystem());
            resp.setDescription(dept.getDescription());
            if (navigationOnly) {
                resp.setNavigationOnly(true);
            }
            nodes.put(dept.getId(), resp);
        }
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
        this.sortDeptTree(roots);
        return roots;
    }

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
     * 更新子部门祖级列表
     *
     * @param id           部门 ID
     * @param oldAncestors 原祖级列表
     * @param newAncestors 新祖级列表
     */
    private void updateDescendantsAncestors(Long id, String oldAncestors, String newAncestors) {
        List<DeptDO> children = this.queryDescendants(id, true);
        if (CollUtil.isEmpty(children)) {
            return;
        }
        List<DeptDO> updatedDepts = new ArrayList<>(children.size());
        for (DeptDO child : children) {
            DeptDO dept = new DeptDO();
            dept.setId(child.getId());
            dept.setAncestors(child.getAncestors()
                .replaceFirst(Pattern.quote(oldAncestors), Matcher.quoteReplacement(newAncestors)));
            updatedDepts.add(dept);
        }
        baseMapper.updateById(updatedDepts);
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

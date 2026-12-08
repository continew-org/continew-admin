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
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.query.DeptQuery;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.resp.DeptResp;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.data.enums.DatabaseType;
import top.continew.starter.data.util.MetaUtils;

import jakarta.annotation.Resource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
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
    @Lazy
    @Resource
    private UserService userService;
    @Lazy
    @Resource
    private OnlineUserService onlineUserService;

    @Override
    public void beforeCreate(DeptReq req) {
        this.checkNameRepeat(req.getName(), req.getParentId(), null);
        req.setAncestors(this.getAncestors(req.getParentId()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(DeptUserPolicyLockTargetResolver.class)
    public void update(DeptReq req, Long id) {
        super.update(req, id);
    }

    @Override
    public void beforeUpdate(DeptReq req, Long id) {
        this.checkNameRepeat(req.getName(), req.getParentId(), id);
        DeptDO oldDept = super.getById(id);
        String oldName = oldDept.getName();
        DisEnableStatusEnum newStatus = req.getStatus();
        Long oldParentId = oldDept.getParentId();
        if (Boolean.TRUE.equals(oldDept.getIsSystem())) {
            AdminMessages.check(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, newStatus),
                "system.dept.builtInDisable", oldName);
            AdminMessages.check(ObjectUtil.notEqual(req.getParentId(), oldParentId),
                "system.dept.builtInMove", oldName);
        }
        // 启用/禁用部门
        if (ObjectUtil.notEqual(newStatus, oldDept.getStatus())) {
            List<DeptDO> children = this.listChildren(id);
            long enabledChildrenCount = children.stream()
                .filter(dept -> DisEnableStatusEnum.ENABLE.equals(dept.getStatus()))
                .count();
            AdminMessages.check(DisEnableStatusEnum.DISABLE
                .equals(newStatus) && enabledChildrenCount > 0, "system.dept.disableChildrenFirst",
                oldName);
            DeptDO oldParentDept = this.getByParentId(oldParentId);
            AdminMessages
                .check(DisEnableStatusEnum.ENABLE.equals(newStatus) && DisEnableStatusEnum.DISABLE
                    .equals(oldParentDept.getStatus()), "system.dept.enableParentsFirst", oldName);
        }
        // 变更上级部门
        if (ObjectUtil.notEqual(req.getParentId(), oldParentId)) {
            // 更新祖级列表
            String newAncestors = this.getAncestors(req.getParentId());
            req.setAncestors(newAncestors);
            // 更新子级的祖级列表
            this.updateChildrenAncestors(newAncestors, oldDept.getAncestors(), id);
        }
    }

    @Override
    public void afterUpdate(DeptReq req, DeptDO entity) {
        if (DisEnableStatusEnum.DISABLE.equals(req.getStatus())) {
            // 部门禁用后，直属用户的 Access/Refresh Session 必须立即失效。下级部门要求
            // 先逐级禁用，因此只处理当前部门即可。
            userService.listIdByDeptId(entity.getId()).forEach(onlineUserService::kickOut);
        }
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        List<DeptDO> depts = baseMapper.lambdaQuery()
            .select(DeptDO::getName, DeptDO::getIsSystem)
            .in(DeptDO::getId, ids)
            .list();
        Optional<DeptDO> isSystemData = depts.stream().filter(DeptDO::getIsSystem).findFirst();
        AdminMessages.check(isSystemData.isPresent(), "system.dept.builtInDelete",
            isSystemData.orElseGet(DeptDO::new)
                .getName());
        AdminMessages.check(this.countChildren(ids) > 0, "system.dept.hasChildren");
        AdminMessages.check(userService.countByDeptIds(ids) > 0, "system.dept.hasUsers");
        // 删除角色和部门关联
        roleDeptService.deleteByDeptIds(ids);
    }

    @Override
    public List<DeptDO> listChildren(Long id) {
        DatabaseType databaseType =
            MetaUtils.getDatabaseTypeOrDefault(dataSource, DatabaseType.MYSQL);
        return baseMapper.lambdaQuery().apply(databaseType.findInSet(id, "ancestors")).list();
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
    public void checkManageableDepts(Collection<Long> deptIds) {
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
        UserContext userContext = UserContextHolder.getContext();
        AdminMessages.check(userContext == null, "system.dataPermission.contextMissing");
        if (userContext.isSuperAdmin() || userContext.isTenantAdmin()) {
            return;
        }
        Set<RoleContext> roles = CollUtil.emptyIfNull(userContext.getRoles());
        if (roles.stream().anyMatch(role -> DataScopeEnum.ALL.equals(role.getDataScope()))) {
            return;
        }
        Set<Long> manageableDeptIds = this.listManageableDeptIds(userContext, roles);
        AdminMessages.check(
            distinctDeptIds.stream().anyMatch(id -> !manageableDeptIds.contains(id)),
            "system.user.deptOutOfScope");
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
        manageableDeptIds.addAll(roleDeptService.listDeptIdByRoleIds(customRoleIds));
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
     * 检查名称是否重复
     *
     * @param name     名称
     * @param parentId 上级 ID
     * @param id       ID
     */
    private void checkNameRepeat(String name, Long parentId, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(DeptDO::getName, name)
            .eq(DeptDO::getParentId, parentId)
            .ne(id != null, DeptDO::getId, id)
            .exists(), "system.dept.nameDuplicate", name);
    }

    /**
     * 获取祖级列表
     *
     * @param parentId 上级部门
     * @return 祖级列表
     */
    private String getAncestors(Long parentId) {
        DeptDO parentDept = this.getByParentId(parentId);
        return "%s,%s".formatted(parentDept.getAncestors(), parentId);
    }

    /**
     * 根据上级部门 ID 查询
     *
     * @param parentId 上级部门 ID
     * @return 上级部门信息
     */
    private DeptDO getByParentId(Long parentId) {
        DeptDO parentDept = baseMapper.selectById(parentId);
        AdminMessages.check(parentDept == null, "system.dept.parentMissing");
        return parentDept;
    }

    /**
     * 查询子部门数量
     *
     * @param ids ID 列表
     * @return 子部门数量
     */
    private Long countChildren(List<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return 0L;
        }
        DatabaseType databaseType =
            MetaUtils.getDatabaseTypeOrDefault(dataSource, DatabaseType.MYSQL);
        return ids.stream()
            .mapToLong(id -> baseMapper.lambdaQuery().apply(databaseType.findInSet(id, "ancestors"))
                .count())
            .sum();
    }

    /**
     * 更新子部门祖级列表
     *
     * @param newAncestors 新祖级列表
     * @param oldAncestors 原祖级列表
     * @param id           ID
     */
    private void updateChildrenAncestors(String newAncestors, String oldAncestors, Long id) {
        List<DeptDO> children = this.listChildren(id);
        if (CollUtil.isEmpty(children)) {
            return;
        }
        List<DeptDO> updatedDepts = new ArrayList<>(children.size());
        // 祖级路径按字面量匹配，正则在循环外编译一次复用，避免每次迭代重复编译
        Pattern oldAncestorPattern = Pattern.compile(oldAncestors, Pattern.LITERAL);
        for (DeptDO child : children) {
            DeptDO dept = new DeptDO();
            dept.setId(child.getId());
            Matcher matcher = oldAncestorPattern.matcher(child.getAncestors());
            dept.setAncestors(matcher.replaceFirst(Matcher.quoteReplacement(newAncestors)));
            updatedDepts.add(dept);
        }
        baseMapper.updateById(updatedDepts);
    }
}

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
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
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
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataRuleDO;
import top.continew.admin.system.model.query.RoleQuery;
import top.continew.admin.system.model.req.RolePermissionUpdateReq;
import top.continew.admin.system.model.req.RoleReq;
import top.continew.admin.system.model.resp.MenuResp;
import top.continew.admin.system.model.resp.role.RoleDetailResp;
import top.continew.admin.system.model.resp.role.RoleResp;
import top.continew.admin.system.service.MenuService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;

import jakarta.annotation.Resource;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * 角色业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Service
@RequiredArgsConstructor
public class RoleServiceImpl
    extends BaseServiceImpl<RoleMapper, RoleDO, RoleResp, RoleDetailResp, RoleQuery, RoleReq>
    implements RoleService {

    @Resource
    private MenuService menuService;
    @Resource
    private UserRoleService userRoleService;
    private final RoleMenuService roleMenuService;
    private final RoleDeptService roleDeptService;
    private final RoleDataRuleMapper roleDataRuleMapper;
    private final RoleDataFieldMapper roleDataFieldMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(RoleReq req) {
        this.checkNameRepeat(req.getName(), null);
        String code = req.getCode();
        this.checkCodeRepeat(code, null);
        // 防止租户添加超级管理员
        AdminMessages.check(ObjectUtil.equal(RoleCodeEnum.SUPER_ADMIN.getCode(), code),
            "system.role.codeReserved", code);
        // 新增信息
        Long roleId = super.create(req);
        // 保存角色和部门关联
        roleDeptService.add(req.getDeptIds(), roleId);
        return roleId;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(RoleReq req, Long id) {
        this.checkNameRepeat(req.getName(), id);
        RoleDO oldRole = super.getById(id);
        AdminMessages.check(ObjectUtil.notEqual(req.getCode(), oldRole.getCode()),
            "system.role.codeImmutable");
        DataScopeEnum oldDataScope = oldRole.getDataScope();
        if (Boolean.TRUE.equals(oldRole.getIsSystem())) {
            AdminMessages.check(ObjectUtil.notEqual(req.getDataScope(), oldDataScope),
                "system.role.builtInDataScope", oldRole.getName());
        }
        // 更新信息
        super.update(req, id);
        if (RoleCodeEnum.isSuperRoleCode(req.getCode())) {
            return;
        }
        // 保存角色和部门关联
        boolean isSaveDeptSuccess = roleDeptService.add(req.getDeptIds(), id);
        // 数据权限有变更时同步在线用户权限信息
        if (isSaveDeptSuccess || ObjectUtil.notEqual(req.getDataScope(), oldDataScope)) {
            TransactionUtils.afterCommit(() -> this.updateUserContext(id));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateDataScope(Long roleId,
        DataScopeEnum dataScope,
        List<Long> deptIds,
        Boolean deptCheckStrictly) {
        AdminMessages.check(dataScope == null, "system.role.dataScopeRequired");
        RoleDO role = this.getById(roleId);
        AdminMessages.check(role == null, "system.role.unavailable");
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()), "system.role.builtInDataScope",
            role.getName());
        List<Long> normalizedDeptIds = dataScope == DataScopeEnum.CUSTOM
            ? CollUtil.emptyIfNull(deptIds).stream().filter(ObjectUtil::isNotNull).distinct()
                .toList()
            : Collections.emptyList();
        AdminMessages.check(dataScope == DataScopeEnum.CUSTOM && CollUtil
            .isEmpty(normalizedDeptIds), "system.role.customScopeDeptRequired");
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
    @CacheEvict(cacheNames = CacheConstants.ROLE_MENU_KEY_PREFIX, key = "#id")
    public void updatePermission(Long id, RolePermissionUpdateReq req) {
        RoleDO role = super.getById(id);
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()),
            "system.role.builtInPermissions", role.getName());
        // 保存角色和菜单关联
        boolean isSaveMenuSuccess = roleMenuService.add(req.getMenuIds(), id);
        baseMapper.lambdaUpdate()
            .set(RoleDO::getMenuCheckStrictly, req.getMenuCheckStrictly())
            .eq(RoleDO::getId, id)
            .update();
        // 功能权限有变更时同步在线用户权限信息
        if (isSaveMenuSuccess) {
            TransactionUtils.afterCommit(() -> this.updateUserContext(id));
        }
    }

    @Override
    public void assignToUsers(Long id, List<Long> userIds) {
        RoleDO role = super.getById(id);
        AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()), "system.role.builtInAssign",
            role.getName());
        // 保存用户和角色关联
        userRoleService.assignRoleToUsers(id, userIds);
        // 更新用户上下文
        this.updateUserContext(id);
    }

    @Override
    public void updateUserContext(Long roleId) {
        List<Long> userIds = userRoleService.listUserIdByRoleId(roleId);
        userIds.forEach(userId -> {
            UserContext userContext = UserContextHolder.getContext(userId);
            if (userContext != null) {
                userContext.setRoles(this.listByUserId(userId));
                userContext.setPermissions(this.listPermissionByUserId(userId));
                // 目标是他人会话，只写会话不写线程本地，否则当前请求后续会把他人的上下文当作自己的
                UserContextHolder.updateSessionContext(userContext);
            }
        });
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

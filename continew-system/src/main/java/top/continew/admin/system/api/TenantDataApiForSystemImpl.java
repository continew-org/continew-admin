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

package top.continew.admin.system.api;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.collection.ListUtil;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.api.tenant.PackageMenuApi;
import top.continew.admin.common.api.tenant.TenantApi;
import top.continew.admin.common.api.tenant.TenantDataApi;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.common.model.dto.TenantDTO;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.mapper.LogMapper;
import top.continew.admin.system.mapper.MessageLogMapper;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.mapper.RoleDeptMapper;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.data.DataRuleConditionMapper;
import top.continew.admin.system.mapper.data.DataRuleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.mapper.user.UserPasswordHistoryMapper;
import top.continew.admin.system.mapper.user.UserSocialMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.SessionRefreshTaskDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.RoleMenuService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserRoleService;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 租户数据 API 实现
 *
 * @author 小熊
 * @author Charles7c
 * @since 3.4.1
 */
@Service
@RequiredArgsConstructor
public class TenantDataApiForSystemImpl implements TenantDataApi {

    private final PackageMenuApi packageMenuApi;
    private final TenantApi tenantApi;
    private final UserRoleService userRoleService;
    private final FileService fileService;
    private final RoleMenuService roleMenuService;
    private final DeptMapper deptMapper;
    private final RoleMapper roleMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final DataRuleMapper dataRuleMapper;
    private final DataRuleConditionMapper dataRuleConditionMapper;
    private final RoleDataRuleMapper roleDataRuleMapper;
    private final RoleDataFieldMapper roleDataFieldMapper;
    private final LogMapper logMapper;
    private final MessageMapper messageMapper;
    private final MessageLogMapper messageLogMapper;
    private final NoticeMapper noticeMapper;
    private final RoleDeptMapper roleDeptMapper;
    private final UserMapper userMapper;
    private final UserPasswordHistoryMapper userPasswordHistoryMapper;
    private final UserRoleMapper userRoleMapper;
    private final UserSocialMapper userSocialMapper;
    private final SessionInvalidationService sessionInvalidationService;
    private final RefreshTokenService refreshTokenService;
    private final SessionRefreshTaskManager sessionRefreshTaskManager;
    private final UserContextLock userContextLock;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void init(TenantDTO tenant) {
        Long tenantId = tenant.getId();
        TenantUtils.execute(tenantId, () -> {
            // 初始化部门
            Long deptId = this.initDeptData(tenant);
            // 初始化角色
            Long roleId = this.initRoleData();
            // 角色绑定菜单
            List<Long> menuIds = packageMenuApi.listMenuIdsByPackageId(tenant.getPackageId());
            roleMenuService.add(menuIds, roleId);
            // 初始化管理用户
            Long userId = this.initUserData(tenant, deptId);
            // 用户绑定角色（租户初始用户与角色均为内置数据，走专用授权入口）
            userRoleService.assignRoleToUsersForInit(roleId, ListUtil.of(userId));
            // 租户绑定用户
            tenantApi.bindAdminUser(tenantId, userId);
        });
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clear() {
        // 会话失效注册为事务提交后的动作，避免租户数据清理回滚时误踢出用户。
        this.invalidateSessions(TenantContextHolder.getTenantId());
        Wrapper queryWrapper = Wrappers.query().eq("1", 1);
        // 部门清除
        deptMapper.delete(queryWrapper);
        // 文件清除
        List<Long> fileIds = CollUtils.mapToList(fileService.list(), FileDO::getId);
        if (!fileIds.isEmpty()) {
            fileService.delete(fileIds);
        }
        // 日志清除
        logMapper.delete(queryWrapper);
        // 消息清除
        messageMapper.delete(queryWrapper);
        // 消息日志清除
        messageLogMapper.delete(queryWrapper);
        // 通知清除
        noticeMapper.delete(queryWrapper);
        // 角色相关数据清除
        roleMapper.delete(queryWrapper);
        roleDeptMapper.delete(queryWrapper);
        roleMenuMapper.delete(queryWrapper);
        // 数据权限相关数据清除
        roleDataRuleMapper.delete(queryWrapper);
        roleDataFieldMapper.delete(queryWrapper);
        dataRuleConditionMapper.delete(queryWrapper);
        dataRuleMapper.delete(queryWrapper);
        // 用户数据清除
        userMapper.delete(queryWrapper);
        userPasswordHistoryMapper.delete(queryWrapper);
        userRoleMapper.delete(queryWrapper);
        userSocialMapper.delete(queryWrapper);
    }

    @Override
    public void invalidateSessions() {
        this.invalidateSessions(TenantContextHolder.getTenantId());
    }

    /**
     * 使指定租户下用户会话失效并调度上下文刷新任务。
     *
     * @param tenantId 租户 ID
     */
    private void invalidateSessions(Long tenantId) {
        sessionInvalidationService.invalidateTenant(tenantId);
        // 刷新会话撤销只阻断续期，已签发 Access Token 须按用户踢出才会立即拒绝；
        // 启动巡检无登录上下文，用户 ID 查询不能走数据权限拦截
        List<Long> userIds = userMapper.selectIdsByTenantId(tenantId);
        Map<Long, List<Long>> taskIdsByUser = sessionRefreshTaskManager.scheduleInvalidate(userIds,
            tenantId);
        TransactionUtils.afterCommitEach(this.buildKickoutActions(userIds, taskIdsByUser));
    }

    /**
     * 为每个用户构建按锁串行执行的踢出动作。
     *
     * @param userIds 用户 ID 集合
     * @param taskIdsByUser 按用户 ID 分组的任务 ID 列表
     * @return 踢出动作列表
     */
    private List<Runnable> buildKickoutActions(List<Long> userIds,
        Map<Long, List<Long>> taskIdsByUser) {
        List<Runnable> kickoutActions = new ArrayList<>(userIds.size());
        for (Long userId : userIds) {
            List<Long> taskIds = taskIdsByUser.getOrDefault(userId, List.of());
            kickoutActions.add(() -> userContextLock.execute(userId,
                () -> this.kickoutClaimedUser(userId, taskIds)));
        }
        return kickoutActions;
    }

    /**
     * 认领用户刷新任务并执行会话失效补偿。
     *
     * @param userId 用户 ID
     * @param taskIds 任务 ID 列表
     */
    private void kickoutClaimedUser(Long userId, List<Long> taskIds) {
        SessionRefreshTaskManager.ClaimLease lease = sessionRefreshTaskManager.claim(taskIds);
        if (lease == null || lease.isEmpty()) {
            return;
        }
        boolean kickoutSucceeded = false;
        try {
            if (!this.hasActiveLease(lease)) {
                return;
            }
            List<SessionRefreshTaskDO> fullInvalidationTasks = lease.tasks()
                .stream()
                .filter(task -> !isRevokeOnly(task))
                .toList();
            boolean kickoutRequired = !fullInvalidationTasks.isEmpty();
            if (kickoutRequired && !sessionRefreshTaskManager.markCompensationRequired(
                fullInvalidationTasks, lease.token())) {
                return;
            }
            InvalidationResult result = this.invalidateSession(userId, kickoutRequired);
            kickoutSucceeded = result.kickoutSucceeded();
            if (result.failure() != null) {
                throw result.failure();
            }
            sessionRefreshTaskManager.complete(lease.taskIds(), lease.token());
        } catch (RuntimeException e) {
            this.recordLeaseFailure(lease, e, kickoutSucceeded);
            throw e;
        }
    }

    /**
     * 按需踢出用户并撤销其刷新令牌，返回失效结果。
     *
     * @param userId 用户 ID
     * @param kickoutRequired 是否要求强制下线
     * @return 会话失效结果
     */
    private InvalidationResult invalidateSession(Long userId, boolean kickoutRequired) {
        boolean kickoutSucceeded = false;
        RuntimeException failure = null;
        if (kickoutRequired) {
            try {
                StpUtil.kickout(userId);
                kickoutSucceeded = true;
            } catch (RuntimeException e) {
                failure = e;
            }
        }
        try {
            refreshTokenService.revokeByUser(userId);
        } catch (RuntimeException e) {
            if (failure == null) {
                failure = e;
            } else if (failure != e) {
                failure.addSuppressed(e);
            }
        }
        return new InvalidationResult(kickoutSucceeded, failure);
    }

    private record InvalidationResult(boolean kickoutSucceeded, RuntimeException failure) {
    }

    /**
     * 判断租约中是否仍有任务处于当前令牌的认领状态。
     *
     * @param lease 任务认领租约
     * @return 是否存在有效认领任务
     */
    private boolean hasActiveLease(SessionRefreshTaskManager.ClaimLease lease) {
        return lease.taskIds()
            .stream()
            .anyMatch(taskId -> sessionRefreshTaskManager.isClaimed(taskId, lease.token()));
    }

    /**
     * 判断任务是否仅要求撤销刷新会话。
     *
     * @param task 会话刷新任务
     * @return 是否仅撤销刷新令牌
     */
    private static boolean isRevokeOnly(SessionRefreshTaskDO task) {
        return task != null && Integer.valueOf(1).equals(task.getRevokeRequired());
    }

    /**
     * 记录租约内各任务的失败状态，并将记录异常作为附属异常保存。
     *
     * @param lease 任务认领租约
     * @param failure 失败异常
     * @param revokeRequired 撤销要求标识
     */
    private void recordLeaseFailure(SessionRefreshTaskManager.ClaimLease lease,
        RuntimeException failure,
        boolean revokeRequired) {
        try {
            for (SessionRefreshTaskDO task : lease.tasks()) {
                sessionRefreshTaskManager.recordFailure(task, lease.token(), revokeRequired);
            }
        } catch (RuntimeException recordFailure) {
            if (recordFailure != failure) {
                failure.addSuppressed(recordFailure);
            }
        }
    }

    /**
     * 初始化部门数据
     *
     * @param tenant 租户信息
     * @return 部门 ID
     */
    private Long initDeptData(TenantDTO tenant) {
        DeptDO dept = new DeptDO();
        dept.setName(tenant.getName());
        dept.setParentId(GlobalConstants.ROOT_PARENT_ID);
        dept.setAncestors(GlobalConstants.ROOT_PARENT_ID.toString());
        dept.setDescription("系统初始部门");
        dept.setSort(1);
        dept.setStatus(DisEnableStatusEnum.ENABLE);
        dept.setIsSystem(true);
        deptMapper.insert(dept);
        return dept.getId();
    }

    /**
     * 初始化角色数据
     *
     * @return 角色 ID
     */
    private Long initRoleData() {
        RoleDO role = new RoleDO();
        RoleCodeEnum tenantAdmin = RoleCodeEnum.TENANT_ADMIN;
        role.setName(tenantAdmin.getDescription());
        role.setCode(tenantAdmin.getCode());
        role.setDataScope(DataScopeEnum.ALL);
        role.setDescription("系统初始角色");
        role.setSort(1);
        role.setIsSystem(true);
        role.setMenuCheckStrictly(true);
        role.setDeptCheckStrictly(true);
        roleMapper.insert(role);
        return role.getId();
    }

    /**
     * 初始化用户数据
     *
     * @param tenant 租户信息
     * @param deptId 部门 ID
     * @return 用户 ID
     */
    private Long initUserData(TenantDTO tenant, Long deptId) {
        // 解密密码
        String password =
            SecureUtils.decryptPasswordByRsaPrivateKey(tenant.getAdminPassword(),
                "auth.password.decryptFailed", true);
        // 初始化用户
        UserDO user = new UserDO();
        user.setUsername(tenant.getAdminUsername());
        user.setNickname(RoleCodeEnum.TENANT_ADMIN.getDescription());
        user.setPassword(password);
        user.setGender(GenderEnum.UNKNOWN);
        user.setDescription("系统初始用户");
        user.setStatus(DisEnableStatusEnum.ENABLE);
        user.setIsSystem(true);
        user.setPwdResetTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
        user.setDeptId(deptId);
        userMapper.insert(user);
        return user.getId();
    }
}

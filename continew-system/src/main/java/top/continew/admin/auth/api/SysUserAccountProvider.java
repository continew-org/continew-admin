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

package top.continew.admin.auth.api;

import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_EXPIRATION_DAYS;
import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_EXPIRATION_WARNING_DAYS;

import cn.hutool.core.bean.BeanUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import top.continew.admin.common.api.auth.AccountProvider;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 系统用户（{@code sys_user} 表）账号体系，即默认账号体系，账号类型为 {@link AccountTypes#SYS_USER}。
 *
 * @author KAI
 * @since 5.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SysUserAccountProvider implements AccountProvider {

    private final UserService userService;
    private final DeptService deptService;
    private final RoleService roleService;
    private final OptionService optionService;
    private final ThreadPoolTaskExecutor threadPoolTaskExecutor;

    @Override
    public String getAccountType() {
        return AccountTypes.SYS_USER;
    }

    @Override
    public String getLabel() {
        return AdminMessages.text("auth.accountType.SYS_USER");
    }

    @Override
    public AuthAccount reload(Long accountId, Long tenantId) {
        AtomicReference<UserDO> user = new AtomicReference<>();
        TenantUtils.execute(tenantId, () -> {
            user.set(userService.getById(accountId));
            if (user.get() != null) {
                this.checkUserStatus(user.get());
            }
        });
        return user.get() == null ? null : new SysUserAccount(user.get());
    }

    /**
     * 构建刷新时也必须使用的最新权限上下文，避免角色变更后继续沿用旧权限
     */
    @Override
    public UserContext buildContext(AuthAccount account, Long tenantId) {
        UserDO user = ((SysUserAccount) account).user();
        Long userId = user.getId();
        CompletableFuture<Set<String>> permissionFuture = CompletableFuture.supplyAsync(() -> {
            Set<String> permissions = new HashSet<>();
            TenantUtils.execute(tenantId,
                () -> permissions.addAll(roleService.listPermissionByUserId(userId)));
            return permissions;
        }, threadPoolTaskExecutor);
        CompletableFuture<Set<RoleContext>> roleFuture = CompletableFuture.supplyAsync(() -> {
            Set<RoleContext> roles = new HashSet<>();
            TenantUtils.execute(tenantId, () -> roles.addAll(roleService.listByUserId(userId)));
            return roles;
        }, threadPoolTaskExecutor);
        CompletableFuture<Integer> passwordExpirationDaysFuture = CompletableFuture.supplyAsync(
            () -> optionService.getValueByCode2Int(PASSWORD_EXPIRATION_DAYS.name()),
            threadPoolTaskExecutor);
        CompletableFuture.allOf(permissionFuture, roleFuture, passwordExpirationDaysFuture).join();

        UserContext context = new UserContext(permissionFuture.join(), roleFuture.join(),
            passwordExpirationDaysFuture.join());
        BeanUtil.copyProperties(user, context);
        // 到期前提醒天数只影响提示，读取失败按不提醒处理，不能因此影响登录
        try {
            context.setPasswordExpirationWarningDays(optionService
                .getValueByCode2Int(PASSWORD_EXPIRATION_WARNING_DAYS.name()));
        } catch (Exception e) {
            log.warn("读取密码到期提醒天数失败，按不提醒处理", e);
            context.setPasswordExpirationWarningDays(GlobalConstants.Boolean.NO);
        }
        return context;
    }

    /**
     * 登录与刷新都不能绕过用户或部门禁用校验
     *
     * @param user 用户信息
     */
    private void checkUserStatus(UserDO user) {
        AdminMessages.check(DisEnableStatusEnum.DISABLE.equals(user.getStatus()),
            "auth.account.disabled");
        DeptDO dept = deptService.getById(user.getDeptId());
        AdminMessages.check(dept == null, "auth.account.deptMissing");
        AdminMessages.check(DisEnableStatusEnum.DISABLE.equals(dept.getStatus()),
            "auth.account.deptDisabled");
    }
}

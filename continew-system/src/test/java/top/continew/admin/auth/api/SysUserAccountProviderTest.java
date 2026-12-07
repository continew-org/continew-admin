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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.Set;

/**
 * 系统用户账号体系单元测试。
 *
 * <p>覆盖重新加载时的用户与部门状态复查，以及权限、角色和密码策略上下文的构建。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
class SysUserAccountProviderTest {

    private static final long USER_ID = 1L;
    private static final long DEPT_ID = 100L;
    private static final long TENANT_ID = 7L;

    private UserService userService;
    private DeptService deptService;
    private RoleService roleService;
    private OptionService optionService;
    private SysUserAccountProvider provider;
    private MockedStatic<TenantUtils> tenantUtils;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        deptService = mock(DeptService.class);
        roleService = mock(RoleService.class);
        optionService = mock(OptionService.class);
        // 同线程执行，静态桩的租户上下文才对异步任务可见
        ThreadPoolTaskExecutor inline = new ThreadPoolTaskExecutor() {

            @Override
            public void execute(Runnable task) {
                task.run();
            }
        };
        provider = new SysUserAccountProvider(userService, deptService, roleService,
            optionService, inline);
        tenantUtils = mockStatic(TenantUtils.class);
        tenantUtils.when(() -> TenantUtils.execute(any(), any(Runnable.class)))
            .thenAnswer(invocation -> {
                invocation.getArgument(1, Runnable.class).run();
                return null;
            });
    }

    @AfterEach
    void tearDown() {
        tenantUtils.close();
    }

    @Test
    void shouldReloadAccountAndExposeCredentialVersion() {
        UserDO user = user(DisEnableStatusEnum.ENABLE);
        when(userService.getById(USER_ID)).thenReturn(user);
        when(deptService.getById(DEPT_ID)).thenReturn(dept(DisEnableStatusEnum.ENABLE));

        AuthAccount account = provider.reload(USER_ID, TENANT_ID);

        assertEquals(USER_ID, account.getId());
        assertEquals("admin", account.getUsername());
        assertEquals("管理员", account.getNickname());
        assertEquals(user.getPwdResetTime(), account.getCredentialVersion());
    }

    @Test
    void shouldReturnNullWhenUserMissing() {
        when(userService.getById(USER_ID)).thenReturn(null);

        assertNull(provider.reload(USER_ID, TENANT_ID));
    }

    @Test
    void shouldRejectDisabledUser() {
        when(userService.getById(USER_ID)).thenReturn(user(DisEnableStatusEnum.DISABLE));
        when(deptService.getById(DEPT_ID)).thenReturn(dept(DisEnableStatusEnum.ENABLE));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> provider.reload(USER_ID, TENANT_ID));
        assertEquals("此账号已被禁用，如有疑问，请联系管理员", exception.getMessage());
    }

    @Test
    void shouldRejectMissingDept() {
        when(userService.getById(USER_ID)).thenReturn(user(DisEnableStatusEnum.ENABLE));
        when(deptService.getById(DEPT_ID)).thenReturn(null);

        BusinessException exception = assertThrows(BusinessException.class,
            () -> provider.reload(USER_ID, TENANT_ID));
        assertEquals("此账号所属部门不存在", exception.getMessage());
    }

    @Test
    void shouldRejectDisabledDept() {
        when(userService.getById(USER_ID)).thenReturn(user(DisEnableStatusEnum.ENABLE));
        when(deptService.getById(DEPT_ID)).thenReturn(dept(DisEnableStatusEnum.DISABLE));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> provider.reload(USER_ID, TENANT_ID));
        assertEquals("此账号所属部门已被禁用，如有疑问，请联系管理员", exception.getMessage());
    }

    @Test
    void shouldBuildContextFromRolesPermissionsAndPasswordPolicy() {
        UserDO user = user(DisEnableStatusEnum.ENABLE);
        RoleContext role = new RoleContext();
        role.setId(2L);
        role.setCode("test_admin");
        when(roleService.listPermissionByUserId(USER_ID)).thenReturn(Set.of("system:user:list"));
        when(roleService.listByUserId(USER_ID)).thenReturn(Set.of(role));
        when(optionService.getValueByCode2Int("PASSWORD_EXPIRATION_DAYS")).thenReturn(90);
        when(optionService.getValueByCode2Int("PASSWORD_EXPIRATION_WARNING_DAYS")).thenReturn(7);

        UserContext context = provider.buildContext(new SysUserAccount(user), TENANT_ID);

        assertEquals(USER_ID, context.getId());
        assertEquals("admin", context.getUsername());
        assertEquals(DEPT_ID, context.getDeptId());
        assertEquals(user.getPwdResetTime(), context.getPwdResetTime());
        assertEquals(Set.of("system:user:list"), context.getPermissions());
        assertEquals(Set.of("test_admin"), context.getRoleCodes());
        assertEquals(90, context.getPasswordExpirationDays());
        assertEquals(7, context.getPasswordExpirationWarningDays());
    }

    @Test
    void shouldFallBackToNoWarningWhenWarningDaysUnreadable() {
        when(roleService.listPermissionByUserId(USER_ID)).thenReturn(Set.of());
        when(roleService.listByUserId(USER_ID)).thenReturn(Set.of());
        when(optionService.getValueByCode2Int("PASSWORD_EXPIRATION_DAYS")).thenReturn(90);
        when(optionService.getValueByCode2Int("PASSWORD_EXPIRATION_WARNING_DAYS"))
            .thenThrow(new IllegalStateException("option missing"));

        UserContext context = provider.buildContext(new SysUserAccount(user(
            DisEnableStatusEnum.ENABLE)), TENANT_ID);

        assertEquals(0, context.getPasswordExpirationWarningDays());
        assertTrue(context.getPermissions().isEmpty());
    }

    private UserDO user(DisEnableStatusEnum status) {
        UserDO user = new UserDO();
        user.setId(USER_ID);
        user.setUsername("admin");
        user.setNickname("管理员");
        user.setDeptId(DEPT_ID);
        user.setStatus(status);
        user.setPwdResetTime(LocalDateTime.of(2026, 1, 1, 0, 0));
        return user;
    }

    private DeptDO dept(DisEnableStatusEnum status) {
        DeptDO dept = new DeptDO();
        dept.setId(DEPT_ID);
        dept.setStatus(status);
        return dept;
    }
}

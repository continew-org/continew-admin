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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import cn.dev33.satoken.exception.NotPermissionException;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.req.user.UserRoleUpdateReq;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserPasswordHistoryService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.admin.system.service.UserSocialService;
import top.continew.starter.core.exception.BusinessException;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/**
 * 用户角色分配权限测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UserServiceImplTest {

    private UserServiceImpl userService;

    private RoleService roleService;

    @BeforeEach
    void setUp() {
        roleService = mock(RoleService.class);
        userService = new UserServiceImpl(
            mock(PasswordEncoder.class),
            mock(UserPasswordHistoryService.class),
            mock(UserSocialService.class),
            mock(UserRoleService.class),
            mock(OptionService.class),
            roleService,
            mock(OnlineUserService.class),
            mock(FileService.class),
            mock(DataFieldPermissionService.class));
    }

    @Test
    void shouldCheckPermissionWhenRolesChanged() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            userService.checkAssignRolePermission(List.of(2L), List.of(1L));

            stpUtil
                .verify(() -> StpUtil.checkPermission("system:user:updateRole"));
        }
    }

    @Test
    void shouldCheckPermissionWhenCreatingUserWithRoles() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            userService.checkAssignRolePermission(List.of(2L), Collections.emptyList());

            stpUtil
                .verify(() -> StpUtil.checkPermission("system:user:updateRole"));
        }
    }

    @Test
    void shouldVerifyAssignableRolesForAddedRoles() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            userService.checkAssignRolePermission(List.of(1L, 2L), List.of(1L));

            stpUtil.verify(() -> StpUtil.checkPermission("system:user:updateRole"));
            verify(roleService).checkAssignableRoles(Set.of(2L));
        }
    }

    @Test
    void shouldNotCheckAssignableRolesWhenRolesUnchanged() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            userService.checkAssignRolePermission(List.of(2L, 1L), List.of(1L, 2L));

            stpUtil.verifyNoInteractions();
            verify(roleService, never()).checkAssignableRoles(any());
        }
    }

    @Test
    void shouldNotCheckPermissionWhenRolesUnchanged() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            userService.checkAssignRolePermission(List.of(2L, 1L), List.of(1L, 2L));

            stpUtil.verifyNoInteractions();
        }
    }

    @Test
    void shouldRejectRoleChangeWithoutPermission() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.checkPermission("system:user:updateRole"))
                .thenThrow(new NotPermissionException("system:user:updateRole"));
            List<Long> newRoleIds = List.of(2L);
            List<Long> oldRoleIds = List.of(1L);

            assertThrows(NotPermissionException.class,
                () -> userService.checkAssignRolePermission(newRoleIds, oldRoleIds));
        }
    }

    @Test
    void shouldRejectUpdateRoleWhenTargetUserMissing() {
        UserMapper userMapper = mock(UserMapper.class);
        doReturn(List.of()).when(userMapper).selectList(any());
        ReflectionTestUtils.setField(userService, "baseMapper", userMapper);
        UserRoleUpdateReq req = new UserRoleUpdateReq();
        req.setRoleIds(List.of(2L));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> userService.updateRole(req, 999L));

        assertEquals("用户不存在", exception.getMessage());
        verify(userMapper).selectList(any());
    }

    @Test
    void shouldRejectCreateUserWithRolesWithoutPermission() {
        UserReq req = new UserReq();
        req.setRoleIds(List.of(2L));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(() -> StpUtil.checkPermission("system:user:updateRole"))
                .thenThrow(new NotPermissionException("system:user:updateRole"));

            assertThrows(NotPermissionException.class, () -> userService.beforeCreate(req));
        }
    }
}

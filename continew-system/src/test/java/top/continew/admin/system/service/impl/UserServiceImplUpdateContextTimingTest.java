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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.session.SaSession;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserPasswordHistoryService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.admin.system.service.UserSocialService;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;
import top.continew.starter.extension.tenant.autoconfigure.TenantProperties;
import top.continew.starter.extension.tenant.config.TenantProvider;
import top.continew.starter.extension.tenant.context.TenantContext;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * 用户信息变更时会话快照同步时机的测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UserServiceImplUpdateContextTimingTest {

    private static final long CURRENT_USER_ID = 1L;
    private static final long TARGET_USER_ID = 2L;

    private UserRoleService userRoleService;
    private RoleService roleService;
    private UserMapper userMapper;
    private UserServiceImpl userService;
    private UserContext targetContext;
    private RefreshSessionStore refreshSessionStore;
    private SessionRefreshTaskManager sessionRefreshTaskManager;
    private SaSession targetSession;
    private MockedStatic<SpringUtil> springUtilMock;

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            UserDO.class.getName()), UserDO.class);
        // 校验工具的校验器实例取自 Spring 上下文，单测环境以 mock 供给
        springUtilMock = mockStatic(SpringUtil.class);
        Validator validator = mock(Validator.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(validator);
        userRoleService = mock(UserRoleService.class);
        roleService = mock(RoleService.class);
        DataFieldPermissionService dataFieldPermissionService =
            mock(DataFieldPermissionService.class);
        when(dataFieldPermissionService.listFieldPermissions(any()))
            .thenReturn(allReadWritePermissions());
        refreshSessionStore = mock(RefreshSessionStore.class);
        userService = new UserServiceImpl(mock(PasswordEncoder.class),
            mock(UserPasswordHistoryService.class),
            mock(UserSocialService.class),
            userRoleService,
            mock(OptionService.class),
            roleService,
            mock(OnlineUserService.class),
            mock(FileService.class),
            dataFieldPermissionService);
        ReflectionTestUtils.setField(userService, "userContextLock",
            new UserContextLock(refreshSessionStore));
        sessionRefreshTaskManager = mock(SessionRefreshTaskManager.class);
        when(sessionRefreshTaskManager.schedule(any(), any()))
            .thenReturn(Map.of(TARGET_USER_ID, List.of(101L)));
        ReflectionTestUtils.setField(userService, "sessionRefreshTaskManager",
            sessionRefreshTaskManager);
        userMapper = mock(UserMapper.class);
        ReflectionTestUtils.setField(userService, "baseMapper", userMapper);
        when(roleService.listByUserId(anyLong())).thenReturn(Set.of());
        when(roleService.listPermissionByUserId(anyLong())).thenReturn(Set.of());
        when(userRoleService.listRoleIdByUserId(anyLong())).thenReturn(List.of());
        targetContext = context(TARGET_USER_ID);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        UserContextHolder.clearContext();
        springUtilMock.close();
        TableInfoHelper.remove(UserDO.class);
    }

    @SuppressWarnings("unchecked")
    private static LambdaQueryChainWrapper<UserDO> mockChain(UserDO oldUser) {
        LambdaQueryChainWrapper<UserDO> chain = mock(LambdaQueryChainWrapper.class);
        when(chain.eq(any(SFunction.class), any())).thenReturn(chain);
        when(chain.ne(anyBoolean(), any(SFunction.class), any())).thenReturn(chain);
        when(chain.exists()).thenReturn(false);
        when(chain.one()).thenReturn(oldUser);
        return chain;
    }

    private static UserDO oldUser() {
        UserDO oldUser = new UserDO();
        oldUser.setId(TARGET_USER_ID);
        oldUser.setUsername("user2");
        oldUser.setNickname("用户2");
        oldUser.setGender(GenderEnum.UNKNOWN);
        oldUser.setDeptId(10L);
        oldUser.setStatus(DisEnableStatusEnum.ENABLE);
        oldUser.setIsSystem(false);
        return oldUser;
    }

    private static List<DataFieldPermissionResp> allReadWritePermissions() {
        return Stream.of("username", "nickname", "phone", "email", "description", "status",
            "deptId").map(fieldKey -> {
                DataFieldPermissionResp resp = new DataFieldPermissionResp();
                resp.setFieldKey(fieldKey);
                resp.setFieldName(fieldKey);
                resp.setWritable(true);
                resp.setAccess(DataFieldAccessEnum.READ_WRITE);
                return resp;
            }).toList();
    }

    private static UserContext context(Long id) {
        UserContext context = new UserContext();
        context.setId(id);
        return context;
    }

    private MockedStatic<StpUtil> stubOnlineTargetUser() {
        MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
        SaSession currentSession = mock(SaSession.class);
        when(currentSession.getModel(SaSession.USER, UserContext.class))
            .thenReturn(context(CURRENT_USER_ID));
        targetSession = mock(SaSession.class);
        when(targetSession.getModel(SaSession.USER, UserContext.class)).thenReturn(targetContext);
        stpUtil.when(StpUtil::getLoginIdDefaultNull).thenReturn(CURRENT_USER_ID);
        stpUtil.when(StpUtil::getSession).thenReturn(currentSession);
        stpUtil.when(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false))
            .thenReturn(targetSession);
        return stpUtil;
    }

    @Test
    void shouldNotWriteSessionSnapshotBeforeCommit() {
        UserDO oldUser = oldUser();
        LambdaQueryChainWrapper<UserDO> chain = mockChain(oldUser);
        when(userMapper.lambdaQuery()).thenReturn(chain);
        when(userMapper.selectList(any())).thenReturn(List.of(oldUser));
        when(userMapper.update(any(UserDO.class), any())).thenReturn(1);
        when(userRoleService.assignRolesToUser(any(), anyLong())).thenReturn(true);
        UserReq req = new UserReq();
        req.setUsername("user2");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        req.setRoleIds(List.of(1L));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            UserContextHolder.setContext(context(CURRENT_USER_ID), false);

            userService.update(req, TARGET_USER_ID);

            // 事务未提交时不写会话快照
            stpUtil.verify(() -> StpUtil.getSessionByLoginId(TARGET_USER_ID, false), never());
        }
    }

    @Test
    void shouldRestoreSessionTenantWhenThreadTenantMissing() {
        long sessionTenantId = 8L;
        targetContext.setTenantId(sessionTenantId);
        TenantProperties properties = new TenantProperties();
        properties.setEnabled(true);
        springUtilMock.when(() -> SpringUtil.getBean(TenantProperties.class))
            .thenReturn(properties);
        TenantProvider tenantProvider = mock(TenantProvider.class);
        TenantContext tenantContext = new TenantContext();
        tenantContext.setTenantId(sessionTenantId);
        when(tenantProvider.getByTenantId(String.valueOf(sessionTenantId), false))
            .thenReturn(tenantContext);
        springUtilMock.when(() -> SpringUtil.getBean(TenantProvider.class))
            .thenReturn(tenantProvider);
        AtomicReference<Long> roleTenantId = new AtomicReference<>();
        when(roleService.listByUserId(TARGET_USER_ID)).thenAnswer(invocation -> {
            roleTenantId.set(TenantContextHolder.getTenantId());
            return Set.of();
        });
        AtomicReference<Long> permissionTenantId = new AtomicReference<>();
        when(roleService.listPermissionByUserId(TARGET_USER_ID)).thenAnswer(invocation -> {
            permissionTenantId.set(TenantContextHolder.getTenantId());
            return Set.of();
        });
        AtomicReference<Long> userTenantId = new AtomicReference<>();
        when(userMapper.selectById(TARGET_USER_ID)).thenAnswer(invocation -> {
            userTenantId.set(TenantContextHolder.getTenantId());
            UserDO refreshedUser = new UserDO();
            refreshedUser.setId(TARGET_USER_ID);
            return refreshedUser;
        });
        try (MockedStatic<StpUtil> ignored = stubOnlineTargetUser()) {
            userService.refreshContext(Set.of(TARGET_USER_ID));

            // 线程无租户上下文时按目标会话所属租户执行查询，刷新后恢复原上下文
            assertEquals(sessionTenantId, roleTenantId.get());
            assertEquals(sessionTenantId, permissionTenantId.get());
            assertEquals(sessionTenantId, userTenantId.get());
            assertNull(TenantContextHolder.getTenantId());
        }
    }

    @Test
    void shouldWriteSessionSnapshotAfterCommit() {
        UserDO oldUser = oldUser();
        LambdaQueryChainWrapper<UserDO> chain = mockChain(oldUser);
        when(userMapper.lambdaQuery()).thenReturn(chain);
        when(userMapper.selectList(any())).thenReturn(List.of(oldUser));
        when(userMapper.update(any(UserDO.class), any())).thenReturn(1);
        when(userRoleService.assignRolesToUser(any(), anyLong())).thenReturn(true);
        UserDO refreshedUser = new UserDO();
        refreshedUser.setId(TARGET_USER_ID);
        refreshedUser.setDeptId(20L);
        when(userMapper.selectById(TARGET_USER_ID)).thenReturn(refreshedUser);
        RoleContext roleContext = new RoleContext(1L, "role_test", DataScopeEnum.SELF);
        when(roleService.listByUserId(TARGET_USER_ID)).thenReturn(Set.of(roleContext));
        when(roleService.listPermissionByUserId(TARGET_USER_ID))
            .thenReturn(Set.of("system:user:list"));
        UserReq req = new UserReq();
        req.setUsername("user2");
        req.setStatus(DisEnableStatusEnum.ENABLE);
        req.setRoleIds(List.of(1L));
        TransactionSynchronizationManager.initSynchronization();
        try (MockedStatic<StpUtil> stpUtil = stubOnlineTargetUser()) {
            UserContextHolder.setContext(context(CURRENT_USER_ID), false);
            doAnswer(invocation -> {
                UserContext written = invocation.getArgument(1);
                assertEquals(Set.of(roleContext), written.getRoles());
                assertEquals(Set.of("system:user:list"), written.getPermissions());
                assertEquals(20L, written.getDeptId());
                return null;
            }).when(targetSession).set(SaSession.USER, targetContext);

            userService.update(req, TARGET_USER_ID);

            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            // 提交后写入快照，目标在线用户的角色、权限与部门随会话刷新
            verify(targetSession).set(SaSession.USER, targetContext);
            verify(sessionRefreshTaskManager).complete(List.of(101L));
            assertEquals(Set.of(roleContext), targetContext.getRoles());
            assertEquals(Set.of("system:user:list"), targetContext.getPermissions());
            assertEquals(20L, targetContext.getDeptId());
        }
    }

    @Test
    void shouldRefreshWhenSessionTenantNullAndCurrentTenantIsDefault() {
        targetContext.setTenantId(null);
        UserDO refreshedUser = new UserDO();
        refreshedUser.setId(TARGET_USER_ID);
        refreshedUser.setDeptId(22L);
        when(userMapper.selectById(TARGET_USER_ID)).thenReturn(refreshedUser);
        try (MockedStatic<StpUtil> ignored = stubOnlineTargetUser();
            MockedStatic<TenantContextHolder> tenantContextHolder =
                mockStatic(TenantContextHolder.class)) {
            tenantContextHolder.when(TenantContextHolder::getTenantId).thenReturn(0L);

            userService.refreshContext(Set.of(TARGET_USER_ID));

            verify(targetSession).set(SaSession.USER, targetContext);
            assertEquals(22L, targetContext.getDeptId());
        }
    }

    @Test
    void shouldRejectMismatchedSessionContextIdBeforeWriting() {
        targetContext.setId(TARGET_USER_ID + 100);
        try (MockedStatic<StpUtil> ignored = stubOnlineTargetUser()) {
            assertThrows(IllegalStateException.class,
                () -> userService.refreshContext(Set.of(TARGET_USER_ID)));

            verify(targetSession, never()).set(any(), any());
        }
    }

    @Test
    void shouldReadLatestSessionSnapshotInsideUserLock() {
        AtomicBoolean locked = new AtomicBoolean(false);
        AuthPolicyLock lock = mock(AuthPolicyLock.class);
        when(refreshSessionStore.lockUserPolicy(TARGET_USER_ID)).thenAnswer(invocation -> {
            locked.set(true);
            return lock;
        });
        doAnswer(invocation -> {
            locked.set(false);
            return null;
        }).when(lock).close();
        RoleContext roleContext = new RoleContext(2L, "role_locked", DataScopeEnum.DEPT);
        when(roleService.listByUserId(TARGET_USER_ID)).thenAnswer(invocation -> {
            assertTrue(locked.get());
            return Set.of(roleContext);
        });
        when(roleService.listPermissionByUserId(TARGET_USER_ID)).thenAnswer(invocation -> {
            assertTrue(locked.get());
            return Set.of("system:role:update");
        });
        when(userMapper.selectById(TARGET_USER_ID)).thenAnswer(invocation -> {
            assertTrue(locked.get());
            UserDO refreshedUser = new UserDO();
            refreshedUser.setId(TARGET_USER_ID);
            refreshedUser.setDeptId(21L);
            return refreshedUser;
        });
        try (MockedStatic<StpUtil> ignored = stubOnlineTargetUser()) {
            when(targetSession.getModel(SaSession.USER, UserContext.class))
                .thenAnswer(invocation -> {
                    assertTrue(locked.get());
                    return targetContext;
                });
            doAnswer(invocation -> {
                assertTrue(locked.get());
                UserContext written = invocation.getArgument(1);
                assertEquals(Set.of(roleContext), written.getRoles());
                assertEquals(Set.of("system:role:update"), written.getPermissions());
                assertEquals(21L, written.getDeptId());
                return null;
            }).when(targetSession).set(SaSession.USER, targetContext);

            userService.refreshContext(Set.of(TARGET_USER_ID));

            InOrder inOrder =
                inOrder(refreshSessionStore, targetSession, roleService, userMapper, lock);
            inOrder.verify(refreshSessionStore).lockUserPolicy(TARGET_USER_ID);
            inOrder.verify(targetSession).getModel(SaSession.USER, UserContext.class);
            inOrder.verify(roleService).listByUserId(TARGET_USER_ID);
            inOrder.verify(roleService).listPermissionByUserId(TARGET_USER_ID);
            inOrder.verify(userMapper).selectById(TARGET_USER_ID);
            inOrder.verify(targetSession).set(SaSession.USER, targetContext);
            inOrder.verify(lock).close();
            assertFalse(locked.get());
        }
    }

}

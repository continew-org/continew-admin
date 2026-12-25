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

package top.continew.admin.auth.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import cn.hutool.json.JSONUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.req.user.UserImportReq;
import top.continew.admin.system.model.req.user.UserImportRowReq;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.cache.redisson.util.RedisUtils;

import java.util.Collection;
import java.util.List;

/**
 * 用户导入认证策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UserImportPolicyLockTargetResolverTest {

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            UserRoleDO.class.getName()), UserRoleDO.class);
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            RoleDO.class.getName()), RoleDO.class);
    }

    @Test
    void shouldResolveExistingUsersAndCurrentAndTargetRoles() {
        UserMapper userMapper = mock(UserMapper.class);
        UserRoleMapper userRoleMapper = mock(UserRoleMapper.class);
        RoleMapper roleMapper = mock(RoleMapper.class);
        when(userMapper.selectIdsByUsernames(List.of("alice", "bob")))
            .thenReturn(List.of(2L, 1L, 1L));
        when(userRoleMapper.selectList(any())).thenReturn(List.of(new UserRoleDO(2L, 7L),
            new UserRoleDO(1L, 8L)));
        RoleDO role = new RoleDO();
        role.setId(9L);
        when(roleMapper.selectList(any())).thenReturn(List.of(role));
        UserImportReq req = new UserImportReq();
        req.setImportKey("key");
        String rows = JSONUtil.toJsonStr(List.of(row("alice", "运维"), row("bob", "运维")));

        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class);
            MockedStatic<RedisUtils> redisUtils = mockStatic(RedisUtils.class)) {
            redisUtils.when(() -> RedisUtils.get(CacheConstants.DATA_IMPORT_KEY + "key"))
                .thenReturn(rows);

            Collection<AuthPolicyLockTarget> userTargets =
                new UserImportPolicyLockTargetResolver(userMapper)
                    .resolve(new Object[] {req});
            Collection<Long> roleIds = new UserImportRolePolicyLockTargetResolver(roleMapper,
                userRoleMapper, userMapper).resolve(new Object[] {req});

            assertThat(userTargets).extracting(AuthPolicyLockTarget::type)
                .containsOnly(AuthPolicyLockTarget.Type.USER);
            assertThat(userTargets).extracting(AuthPolicyLockTarget::key)
                .containsExactly("2", "1");
            assertThat(roleIds).containsExactlyInAnyOrder(7L, 8L, 9L);
        }
    }

    @Test
    void shouldSkipQueriesWhenImportSessionMissing() {
        UserMapper userMapper = mock(UserMapper.class);
        UserRoleMapper userRoleMapper = mock(UserRoleMapper.class);
        RoleMapper roleMapper = mock(RoleMapper.class);
        UserImportReq req = new UserImportReq();
        req.setImportKey("missing");

        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class);
            MockedStatic<RedisUtils> redisUtils = mockStatic(RedisUtils.class)) {
            redisUtils.when(() -> RedisUtils.get(CacheConstants.DATA_IMPORT_KEY + "missing"))
                .thenReturn(null);

            assertThat(new UserImportPolicyLockTargetResolver(userMapper)
                .resolve(new Object[] {req})).isEmpty();
            assertThat(new UserImportRolePolicyLockTargetResolver(roleMapper, userRoleMapper,
                userMapper).resolve(new Object[] {req})).isEmpty();
        }
        verifyNoInteractions(userMapper, userRoleMapper, roleMapper);
    }

    @Test
    void shouldFailClosedWhenImportSessionCannotBeRead() {
        UserMapper userMapper = mock(UserMapper.class);
        UserRoleMapper userRoleMapper = mock(UserRoleMapper.class);
        RoleMapper roleMapper = mock(RoleMapper.class);
        UserImportReq req = new UserImportReq();
        req.setImportKey("broken");

        UserImportPolicyLockTargetResolver userResolver =
            new UserImportPolicyLockTargetResolver(userMapper);
        UserImportRolePolicyLockTargetResolver roleResolver =
            new UserImportRolePolicyLockTargetResolver(roleMapper, userRoleMapper, userMapper);
        try (MockedStatic<SpringUtil> springUtil = mockStatic(SpringUtil.class);
            MockedStatic<RedisUtils> redisUtils = mockStatic(RedisUtils.class)) {
            redisUtils.when(() -> RedisUtils.get(CacheConstants.DATA_IMPORT_KEY + "broken"))
                .thenThrow(new IllegalStateException("redis unavailable"));

            assertThatThrownBy(() -> userResolver.resolve(new Object[] {req}))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> roleResolver.resolve(new Object[] {req}))
                .isInstanceOf(IllegalStateException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
        }
        verifyNoInteractions(userMapper, userRoleMapper, roleMapper);
    }

    @Test
    void shouldRejectInvalidArguments() {
        UserMapper userMapper = mock(UserMapper.class);
        RoleMapper roleMapper = mock(RoleMapper.class);
        UserRoleMapper userRoleMapper = mock(UserRoleMapper.class);

        UserImportPolicyLockTargetResolver userResolver =
            new UserImportPolicyLockTargetResolver(userMapper);
        UserImportRolePolicyLockTargetResolver roleResolver =
            new UserImportRolePolicyLockTargetResolver(roleMapper, userRoleMapper, userMapper);

        assertThatThrownBy(() -> userResolver.resolve(new Object[0]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> roleResolver.resolve(new Object[] {"bad"}))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(userMapper, userRoleMapper, roleMapper);
    }

    private static UserImportRowReq row(String username, String roleName) {
        UserImportRowReq row = new UserImportRowReq();
        row.setUsername(username);
        row.setRoleName(roleName);
        return row;
    }
}

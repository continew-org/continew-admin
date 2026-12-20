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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.req.user.UserRoleUpdateReq;

import java.util.Arrays;
import java.util.List;

/**
 * 角色级与角色关联认证策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class RolePolicyLockTargetResolversTest {

    @BeforeEach
    void setUp() {
        TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(),
            UserRoleDO.class.getName()), UserRoleDO.class);
    }

    @Test
    void shouldResolveRoleArgument() {
        RoleArgumentPolicyLockTargetResolver resolver =
            new RoleArgumentPolicyLockTargetResolver();

        assertThat(resolver.resolve(new Object[] {9L, "ignored"})).containsExactly(9L);
        assertThatThrownBy(() -> resolver.resolve(new Object[0]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {null}))
            .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void shouldResolveRolesFromUserRoleRows() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        UserRoleDO row1 = new UserRoleDO(1L, 3L);
        UserRoleDO row2 = new UserRoleDO(2L, 5L);
        UserRoleDO row3 = new UserRoleDO(3L, 3L);
        when(mapper.selectByIds(List.of(101L, 102L, 103L)))
            .thenReturn(List.of(row1, row2, row3));
        UserRoleRowPolicyLockTargetResolver resolver =
            new UserRoleRowPolicyLockTargetResolver(mapper);

        assertThat(resolver.resolve(new Object[] {List.of(101L, 102L, 103L)}))
            .containsExactlyInAnyOrder(3L, 5L);
    }

    @Test
    void shouldSkipQueryWhenRoleRowIdsEmpty() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        UserRoleRowPolicyLockTargetResolver resolver =
            new UserRoleRowPolicyLockTargetResolver(mapper);

        assertThat(resolver.resolve(new Object[] {List.of()})).isEmpty();
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectInvalidRoleRowIds() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        UserRoleRowPolicyLockTargetResolver resolver =
            new UserRoleRowPolicyLockTargetResolver(mapper);

        assertThatThrownBy(() -> resolver.resolve(new Object[0]))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {101L}))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldResolveCurrentAndTargetRolesForUserRoleUpdate() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(new UserRoleDO(2L, 3L),
            new UserRoleDO(2L, 5L)));
        UserRoleChangePolicyLockTargetResolver resolver =
            new UserRoleChangePolicyLockTargetResolver(mapper);
        UserReq req = new UserReq();
        req.setRoleIds(Arrays.asList(5L, 7L, null));

        assertThat(resolver.resolve(new Object[] {req, 2L})).containsExactlyInAnyOrder(3L, 5L, 7L);

        UserRoleUpdateReq roleUpdateReq = new UserRoleUpdateReq();
        roleUpdateReq.setRoleIds(List.of(8L));
        assertThat(resolver.resolve(new Object[] {roleUpdateReq, 2L}))
            .containsExactlyInAnyOrder(3L, 5L, 8L);
        ArgumentCaptor<LambdaQueryWrapper<UserRoleDO>> captor = ArgumentCaptor
            .forClass(LambdaQueryWrapper.class);
        verify(mapper, times(2)).selectList(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(wrapper -> {
            assertThat(wrapper.getSqlSelect()).contains("role_id");
            assertThat(wrapper.getSqlSegment()).contains("user_id");
            assertThat(wrapper.getParamNameValuePairs()).containsValue(2L);
        });
    }

    @Test
    void shouldResolveRolesForUserCollection() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        when(mapper.selectList(any())).thenReturn(List.of(new UserRoleDO(1L, 3L),
            new UserRoleDO(2L, 7L), new UserRoleDO(1L, 3L)));
        UserRoleChangePolicyLockTargetResolver resolver =
            new UserRoleChangePolicyLockTargetResolver(mapper);

        assertThat(resolver.resolve(new Object[] {Arrays.asList(1L, 2L, null)}))
            .containsExactlyInAnyOrder(3L, 7L);
        ArgumentCaptor<LambdaQueryWrapper<UserRoleDO>> captor = ArgumentCaptor
            .forClass(LambdaQueryWrapper.class);
        verify(mapper).selectList(captor.capture());
        LambdaQueryWrapper<UserRoleDO> wrapper = captor.getValue();
        assertThat(wrapper.getSqlSelect()).contains("role_id");
        assertThat(wrapper.getSqlSegment()).contains("user_id");
        assertThat(wrapper.getParamNameValuePairs()).containsValue(1L).containsValue(2L);
    }

    @Test
    void shouldSkipQueryWhenTargetUsersEmpty() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        UserRoleChangePolicyLockTargetResolver resolver =
            new UserRoleChangePolicyLockTargetResolver(mapper);

        assertThat(resolver.resolve(new Object[] {List.of()})).isEmpty();
        verifyNoInteractions(mapper);
    }

    @Test
    void shouldRejectInvalidUserRoleChangeArguments() {
        UserRoleMapper mapper = mock(UserRoleMapper.class);
        UserRoleChangePolicyLockTargetResolver resolver =
            new UserRoleChangePolicyLockTargetResolver(mapper);

        Object[] missingUserArgs = {new UserReq()};
        Object[] invalidUserArgs = {new UserReq(), "2"};
        assertThatThrownBy(() -> resolver.resolve(missingUserArgs))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(invalidUserArgs))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(mapper);
    }
}

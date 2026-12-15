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
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;

import java.util.Collection;
import java.util.List;

/**
 * 部门认证策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DeptUserPolicyLockTargetResolverTest {

    @Test
    void shouldResolveDirectUsersThroughPurposeFixedQuery() {
        UserMapper userMapper = mock(UserMapper.class);
        when(userMapper.selectIdsByDeptId(5L)).thenReturn(List.of(1L, 2L));
        DeptUserPolicyLockTargetResolver resolver =
            new DeptUserPolicyLockTargetResolver(userMapper);

        Collection<AuthPolicyLockTarget> targets = resolver.resolve(new Object[] {null, 5L});

        assertThat(targets).extracting(AuthPolicyLockTarget::type)
            .containsOnly(AuthPolicyLockTarget.Type.USER);
        assertThat(targets).extracting(AuthPolicyLockTarget::key)
            .containsExactlyInAnyOrder("1", "2");
        verify(userMapper).selectIdsByDeptId(5L);
    }

    @Test
    void shouldRejectInvalidArguments() {
        UserMapper userMapper = mock(UserMapper.class);
        DeptUserPolicyLockTargetResolver resolver =
            new DeptUserPolicyLockTargetResolver(userMapper);

        assertThatThrownBy(() -> resolver.resolve(new Object[] {null}))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(new Object[] {null, "5"}))
            .isInstanceOf(IllegalArgumentException.class);
        verifyNoInteractions(userMapper);
    }
}

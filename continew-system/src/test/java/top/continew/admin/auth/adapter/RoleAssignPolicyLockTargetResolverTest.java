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

import org.junit.jupiter.api.Test;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;

import java.util.Arrays;
import java.util.Collection;
import java.util.List;

/**
 * 角色分配认证策略锁目标解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class RoleAssignPolicyLockTargetResolverTest {

    private final RoleAssignPolicyLockTargetResolver resolver =
        new RoleAssignPolicyLockTargetResolver();

    @Test
    void shouldResolveOnlyAssignedDistinctUserIds() {
        Collection<AuthPolicyLockTarget> targets =
            resolver.resolve(new Object[] {9L, Arrays.asList(2L, null, 1L, 2L), List.of(3L)});

        assertThat(targets).extracting(AuthPolicyLockTarget::type)
            .containsOnly(AuthPolicyLockTarget.Type.USER);
        assertThat(targets).extracting(AuthPolicyLockTarget::key).containsExactly("2", "1");
    }

    @Test
    void shouldReturnEmptyWhenAssignedUsersEmptyOrAllNull() {
        assertThat(resolver.resolve(new Object[] {9L, List.of()})).isEmpty();
        assertThat(resolver.resolve(new Object[] {9L, Arrays.asList(null, null)})).isEmpty();
    }

    @Test
    void shouldIgnoreNonLongElementsInMixedAssignedUsers() {
        Collection<AuthPolicyLockTarget> targets =
            resolver.resolve(new Object[] {9L, Arrays.asList(1L, "2", 3L, null, 1L)});

        assertThat(targets).extracting(AuthPolicyLockTarget::key).containsExactly("1", "3");
    }

    @Test
    void shouldRejectInvalidArguments() {
        Object[] missingUsers = {9L};
        Object[] invalidRoleId = {"9", List.of(1L)};
        Object[] invalidUsers = {9L, 1L};
        assertThatThrownBy(() -> resolver.resolve(missingUsers))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(invalidRoleId))
            .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> resolver.resolve(invalidUsers))
            .isInstanceOf(IllegalArgumentException.class);
    }
}

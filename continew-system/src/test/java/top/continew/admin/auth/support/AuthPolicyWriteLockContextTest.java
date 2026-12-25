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

package top.continew.admin.auth.support;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;

import java.util.Arrays;
import java.util.List;

/**
 * 认证策略写锁持有目标上下文测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AuthPolicyWriteLockContextTest {

    @AfterEach
    void tearDown() {
        AuthPolicyWriteLockContext.clear();
    }

    @Test
    void shouldAllowUnlockedCheckWhenContextAbsent() {
        assertThatCode(() -> {
            AuthPolicyWriteLockContext.requireUsersLocked(List.of(2L));
            AuthPolicyWriteLockContext.requireMenusLocked(List.of(7L));
            AuthPolicyWriteLockContext.requireRolesLocked(List.of(3L));
        }).doesNotThrowAnyException();
    }

    @Test
    void shouldRequireNewlyDiscoveredTargetsToBeLocked() {
        AuthPolicyWriteLockContext.set(List.of(7L), List.of(3L),
            List.of(AuthPolicyLockTarget.user(1L), AuthPolicyLockTarget.tenant(3L)));

        assertThatCode(() -> {
            AuthPolicyWriteLockContext.requireUsersLocked(Arrays.asList(1L, null));
            AuthPolicyWriteLockContext.requireMenusLocked(Arrays.asList(7L, null));
            AuthPolicyWriteLockContext.requireRolesLocked(Arrays.asList(3L, null));
        }).doesNotThrowAnyException();
        assertThatThrownBy(() -> AuthPolicyWriteLockContext.requireUsersLocked(List.of(2L)))
            .isInstanceOf(
                AuthPolicyWriteLockContext.AuthPolicyWriteLockTargetChangedException.class);
        assertThatThrownBy(() -> AuthPolicyWriteLockContext.requireMenusLocked(List.of(8L)))
            .isInstanceOf(
                AuthPolicyWriteLockContext.AuthPolicyWriteLockTargetChangedException.class);
        assertThatThrownBy(() -> AuthPolicyWriteLockContext.requireRolesLocked(List.of(4L)))
            .isInstanceOf(
                AuthPolicyWriteLockContext.AuthPolicyWriteLockTargetChangedException.class);
    }

    @Test
    void shouldRejectNonNumericUserKey() {
        List<AuthPolicyLockTarget> invalidTargets = Arrays
            .asList(new AuthPolicyLockTarget(AuthPolicyLockTarget.Type.USER, "bad"));
        assertThatThrownBy(() -> AuthPolicyWriteLockContext.set(List.of(), List.of(),
            invalidTargets)).isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("不是有效数字");
    }
}

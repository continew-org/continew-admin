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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.ImportPolicyEnum;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.req.user.UserImportReq;
import top.continew.admin.system.model.req.user.UserImportRowReq;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.UserPasswordHistoryService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.admin.system.service.UserSocialService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户资源字段策略测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UserServiceImplFieldPolicyTest {

    private static final long USER_ID = 2L;

    private DataFieldPermissionService dataFieldPermissionService;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        dataFieldPermissionService = mock(DataFieldPermissionService.class);
        userService = new UserServiceImpl(mock(PasswordEncoder.class),
            mock(UserPasswordHistoryService.class),
            mock(UserSocialService.class),
            mock(UserRoleService.class),
            mock(OptionService.class),
            mock(RoleService.class),
            mock(OnlineUserService.class),
            mock(FileService.class),
            dataFieldPermissionService);
    }

    @Test
    void shouldKeepOmittedFieldsOriginalAndApplyWritableValues() {
        UserDO oldUser = oldUser();
        UserReq req = new UserReq();
        req.setNickname("新昵称");
        Map<String, DataFieldPermissionResp> permissions = basePermissions();

        UserReq effective = compose(req, oldUser, List.of(2L), permissions);

        assertThat(effective.getUsername()).isEqualTo("user2");
        assertThat(effective.getNickname()).isEqualTo("新昵称");
        assertThat(effective.getEmail()).isEqualTo("user2@example.com");
        assertThat(effective.getPhone()).isEqualTo("13800138000");
        assertThat(effective.getRoleIds()).containsExactly(2L);
        assertThat(effective.getDeptId()).isEqualTo(10L);
        assertThat(effective.getStatus()).isEqualTo(DisEnableStatusEnum.ENABLE);
        assertThatCode(() -> ReflectionTestUtils.invokeMethod(userService,
            "validateEffectiveUser", effective)).doesNotThrowAnyException();
    }

    @Test
    void shouldAllowExplicitNullOnlyForNullableBusinessFields() {
        UserReq req = new UserReq();
        req.setEmail(null);
        req.setPhone(null);
        req.setDescription(null);

        UserReq effective = compose(req, oldUser(), List.of(2L), basePermissions());

        assertThat(effective.getEmail()).isNull();
        assertThat(effective.getPhone()).isNull();
        assertThat(effective.getDescription()).isNull();

        UserReq nonNullable = new UserReq();
        nonNullable.setNickname(null);
        UserDO originalUser = oldUser();
        List<Long> originalRoles = List.of(2L);
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        assertThatThrownBy(() -> compose(nonNullable, originalUser, originalRoles, permissions))
            .isInstanceOf(BadRequestException.class);
    }

    @Test
    void shouldAcceptReadOnlyOriginalAndRejectDifferentValue() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("email", permission("email", DataFieldAccessEnum.READ_ONLY));
        permissions.put("roleIds", permission("roleIds", DataFieldAccessEnum.READ_ONLY));
        UserReq same = new UserReq();
        same.setEmail("user2@example.com");
        same.setRoleIds(List.of(3L, 2L));
        UserDO originalUser = oldUser();
        List<Long> originalRoles = List.of(2L, 3L);

        UserReq effective = compose(same, originalUser, originalRoles, permissions);
        assertThat(effective.getEmail()).isEqualTo("user2@example.com");
        assertThat(effective.getRoleIds()).containsExactly(2L, 3L);

        UserReq different = new UserReq();
        different.setEmail("other@example.com");
        List<Long> singleRole = List.of(2L);
        assertThatThrownBy(() -> compose(different, originalUser, singleRole, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("只读");

        UserReq differentRoles = new UserReq();
        differentRoles.setRoleIds(List.of(2L, 3L));
        assertThatThrownBy(() -> compose(differentRoles, originalUser, singleRole, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("只读");
    }

    @Test
    void shouldRejectMaskedAndHiddenFieldsEvenWhenPassingOriginalOrNull() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("email", permission("email", DataFieldAccessEnum.MASK));
        permissions.put("nickname", permission("nickname", DataFieldAccessEnum.HIDDEN));
        UserDO originalUser = oldUser();
        List<Long> originalRoles = List.of(2L);

        UserReq masked = new UserReq();
        masked.setEmail("us***@example.com");
        assertThatThrownBy(() -> compose(masked, originalUser, originalRoles, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("脱敏");

        UserReq maskedNull = new UserReq();
        maskedNull.setEmail(null);
        assertThatThrownBy(() -> compose(maskedNull, originalUser, originalRoles, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("脱敏");

        UserReq hidden = new UserReq();
        hidden.setNickname("用户2");
        assertThatThrownBy(() -> compose(hidden, originalUser, originalRoles, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("隐藏");
    }

    @Test
    void shouldDenyCreateWhenRequiredFieldIsNotWritable() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("username", permission("username", DataFieldAccessEnum.READ_ONLY));

        assertThatThrownBy(() -> checkCreateValues(permissions, Map.of()))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("无法创建数据");
    }

    @Test
    void shouldRejectSubmittedValuesForNonWritableFieldsOnCreate() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("email", permission("email", DataFieldAccessEnum.READ_ONLY));
        permissions.put("phone", permission("phone", DataFieldAccessEnum.MASK));
        permissions.put("description", permission("description", DataFieldAccessEnum.HIDDEN));

        Map<String, Object> emailValues = Map.of("email", "a@b.com");
        assertThatThrownBy(() -> checkCreateValues(permissions, emailValues))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("只读");
        Map<String, Object> phoneValues = Map.of("phone", "13800138000");
        assertThatThrownBy(() -> checkCreateValues(permissions, phoneValues))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("脱敏");
        Map<String, Object> descriptionValues = Map.of("description", "");
        assertThatThrownBy(() -> checkCreateValues(permissions, descriptionValues))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("隐藏");
    }

    @Test
    void shouldApplyFieldConstraintsToImportCreateAndUpdate() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("username", permission("username", DataFieldAccessEnum.READ_ONLY));
        UserImportReq req = importReq();
        UserImportRowReq row = importRow();
        row.setNickname("新昵称");

        assertThatThrownBy(() -> checkImport(row, 10L, false, req, null, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("无法创建数据");

        UserDO existing = oldUser();
        row.setUsername("user2");
        row.setNickname("用户2");
        row.setEmail(null);
        row.setPhone(null);
        row.setDescription(null);
        assertThatCode(() -> checkImport(row, 10L, true, req, existing, permissions))
            .doesNotThrowAnyException();

        row.setNickname("不同昵称");
        permissions.put("nickname", permission("nickname", DataFieldAccessEnum.READ_ONLY));
        assertThatThrownBy(() -> checkImport(row, 10L, true, req, existing, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("只读");

        row.setNickname("用户2");
        permissions.put("nickname", permission("nickname", DataFieldAccessEnum.READ_WRITE));
        permissions.put("email", permission("email", DataFieldAccessEnum.HIDDEN));
        row.setEmail("");
        assertThatThrownBy(() -> checkImport(row, 10L, true, req, existing, permissions))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("隐藏");
    }

    @Test
    void shouldRejectCreateWhenRequiredRoleIdsNotWritable() {
        Map<String, DataFieldPermissionResp> permissions = basePermissions();
        permissions.put("roleIds", permission("roleIds", DataFieldAccessEnum.READ_ONLY));

        assertThatThrownBy(() -> checkCreateValues(permissions, Map.of()))
            .isInstanceOf(BadRequestException.class)
            .hasMessageContaining("无法创建数据");
    }

    @Test
    void shouldFailClosedWhenFieldPermissionsUnavailable() {
        when(dataFieldPermissionService.listFieldPermissions(anyString()))
            .thenReturn(Collections.emptyList());

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(userService,
            "getUserFieldPermissions")).isInstanceOf(BusinessException.class)
            .hasMessageContaining("字段权限元数据不可用");
    }

    @Test
    void shouldFailClosedWhenAnyRegisteredFieldPermissionMissing() {
        when(dataFieldPermissionService.listFieldPermissions(anyString()))
            .thenReturn(List.of(permission("username", DataFieldAccessEnum.READ_WRITE)));

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(userService,
            "getUserFieldPermissions")).isInstanceOf(BusinessException.class)
            .hasMessageContaining("字段权限元数据不可用");

        Map<String, DataFieldPermissionResp> incomplete = basePermissions();
        incomplete.remove("email");
        UserDO originalUser = oldUser();
        List<Long> originalRoles = List.of(2L);
        UserReq req = new UserReq();
        assertThatThrownBy(() -> compose(req, originalUser, originalRoles, incomplete))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("字段权限元数据不可用");
        assertThatThrownBy(() -> checkCreateValues(incomplete, Map.of()))
            .isInstanceOf(BusinessException.class)
            .hasMessageContaining("字段权限元数据不可用");
    }

    private UserReq compose(UserReq req, UserDO oldUser, List<Long> oldRoleIds,
        Map<String, DataFieldPermissionResp> permissions) {
        return ReflectionTestUtils.invokeMethod(userService, "composeEffectiveUpdate", req,
            oldUser, oldRoleIds, permissions);
    }

    private void checkCreateValues(Map<String, DataFieldPermissionResp> permissions,
        Map<String, Object> values) {
        ReflectionTestUtils.invokeMethod(userService, "checkCreateFieldValues", permissions,
            values);
    }

    private void checkImport(UserImportRowReq row, Long deptId, boolean update,
        UserImportReq req, UserDO existing, Map<String, DataFieldPermissionResp> permissions) {
        ReflectionTestUtils.invokeMethod(userService, "checkImportRowFieldPermissions", row,
            deptId, update, req, existing, permissions);
    }

    private static UserDO oldUser() {
        UserDO oldUser = new UserDO();
        oldUser.setId(USER_ID);
        oldUser.setUsername("user2");
        oldUser.setNickname("用户2");
        oldUser.setEmail("user2@example.com");
        oldUser.setPhone("13800138000");
        oldUser.setGender(GenderEnum.UNKNOWN);
        oldUser.setDeptId(10L);
        oldUser.setDescription("desc");
        oldUser.setStatus(DisEnableStatusEnum.ENABLE);
        oldUser.setIsSystem(false);
        return oldUser;
    }

    private static UserImportRowReq importRow() {
        UserImportRowReq row = new UserImportRowReq();
        row.setUsername("newuser");
        row.setNickname("新用户");
        row.setDeptName("研发部");
        row.setRoleName("普通用户");
        return row;
    }

    private static UserImportReq importReq() {
        UserImportReq req = new UserImportReq();
        req.setImportKey("test-key");
        req.setDuplicateUser(ImportPolicyEnum.UPDATE);
        req.setDuplicateEmail(ImportPolicyEnum.SKIP);
        req.setDuplicatePhone(ImportPolicyEnum.SKIP);
        req.setDefaultStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private static Map<String, DataFieldPermissionResp> basePermissions() {
        Map<String, DataFieldPermissionResp> permissions = new LinkedHashMap<>();
        permissions.put("username", permission("username", DataFieldAccessEnum.READ_WRITE));
        permissions.put("nickname", permission("nickname", DataFieldAccessEnum.READ_WRITE));
        permissions.put("email", permission("email", DataFieldAccessEnum.READ_WRITE));
        permissions.put("phone", permission("phone", DataFieldAccessEnum.READ_WRITE));
        permissions.put("description",
            permission("description", DataFieldAccessEnum.READ_WRITE));
        permissions.put("status", permission("status", DataFieldAccessEnum.READ_WRITE));
        permissions.put("deptId", permission("deptId", DataFieldAccessEnum.READ_WRITE));
        return permissions;
    }

    private static DataFieldPermissionResp permission(String fieldKey,
        DataFieldAccessEnum access) {
        DataFieldPermissionResp resp = new DataFieldPermissionResp();
        resp.setFieldKey(fieldKey);
        resp.setFieldName(fieldKey);
        resp.setWritable(access == DataFieldAccessEnum.READ_WRITE);
        resp.setAccess(access);
        return resp;
    }
}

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataMaskTypeEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.model.resp.user.UserDetailResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.starter.core.exception.BusinessException;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 数据字段权限合并测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataFieldPermissionServiceImplTest {

    private static final String RESOURCE_KEY = "system.user";
    private static final Long RESOURCE_ID = 1L;

    private DataResourceService dataResourceService;
    private RoleDataFieldMapper roleDataFieldMapper;
    private DataFieldPermissionServiceImpl service;

    @BeforeEach
    void setUp() {
        dataResourceService = mock(DataResourceService.class);
        roleDataFieldMapper = mock(RoleDataFieldMapper.class);
        service = new DataFieldPermissionServiceImpl(dataResourceService, roleDataFieldMapper);
    }

    @Test
    void shouldPreferHiddenOverEveryOtherAccess() {
        assertThat(merge(DataFieldAccessEnum.HIDDEN,
            DataFieldAccessEnum.READ_WRITE)).isEqualTo(DataFieldAccessEnum.HIDDEN);
    }

    @Test
    void shouldPreferMaskOverReadAccess() {
        assertThat(merge(DataFieldAccessEnum.MASK,
            DataFieldAccessEnum.READ_ONLY)).isEqualTo(DataFieldAccessEnum.MASK);
    }

    @Test
    void shouldPreferReadOnlyOverReadWrite() {
        assertThat(merge(DataFieldAccessEnum.READ_WRITE,
            DataFieldAccessEnum.READ_ONLY)).isEqualTo(DataFieldAccessEnum.READ_ONLY);
    }

    @Test
    void shouldKeepReadWriteWhenEveryRoleGrantsIt() {
        assertThat(merge(DataFieldAccessEnum.READ_WRITE, DataFieldAccessEnum.READ_WRITE))
            .isEqualTo(DataFieldAccessEnum.READ_WRITE);
    }

    @Test
    void shouldMaskUnconfiguredSensitiveFieldWhenMaskingByDefault() {
        UserDetailResp resp = detailResp();
        DataResourceFieldDO emailField = field("email", DataMaskTypeEnum.EMAIL);
        DataResourceFieldDO phoneField = field("phone", DataMaskTypeEnum.MOBILE_PHONE);
        Map<String, DataResourceFieldDO> fieldMap =
            Map.of("email", emailField, "phone", phoneField);
        String maskedEmail = service.mask(emailField, "zhangsan@example.com");
        String maskedPhone = service.mask(phoneField, "13811111111");

        ReflectionTestUtils.invokeMethod(service, "applyItem", resp, Map.of(), fieldMap, true);

        assertThat(resp.getEmail()).isEqualTo(maskedEmail);
        assertThat(resp.getPhone()).isEqualTo(maskedPhone);
    }

    @Test
    void shouldKeepUnconfiguredFieldWhenMaskingIsNotDefault() {
        UserDetailResp resp = detailResp();
        Map<String, DataResourceFieldDO> fieldMap = Map.of("email", field("email",
            DataMaskTypeEnum.EMAIL), "phone", field("phone", DataMaskTypeEnum.MOBILE_PHONE));

        ReflectionTestUtils.invokeMethod(service, "applyItem", resp, Map.of(), fieldMap, false);

        assertThat(resp.getEmail()).isEqualTo("zhangsan@example.com");
        assertThat(resp.getPhone()).isEqualTo("13811111111");
    }

    @Test
    void shouldMaskExplicitlyConfiguredFieldWhenDefaultMaskingDisabled() {
        UserDetailResp resp = detailResp();
        DataResourceFieldDO emailField = field("email", DataMaskTypeEnum.EMAIL);
        Map<String, DataResourceFieldDO> fieldMap = Map.of("email", emailField);

        ReflectionTestUtils.invokeMethod(service, "applyItem", resp, Map.of("email",
            DataFieldAccessEnum.MASK), fieldMap, false);

        assertThat(resp.getEmail()).isEqualTo(service.mask(emailField, "zhangsan@example.com"));
    }

    @Test
    void shouldKeepFieldWhenRoleGrantsReadAccess() {
        UserDetailResp resp = detailResp();
        Map<String, DataResourceFieldDO> fieldMap = Map.of("email", field("email",
            DataMaskTypeEnum.EMAIL));

        ReflectionTestUtils.invokeMethod(service, "applyItem", resp, Map.of("email",
            DataFieldAccessEnum.READ_ONLY), fieldMap, true);

        assertThat(resp.getEmail()).isEqualTo("zhangsan@example.com");
    }

    @Test
    void shouldListDefaultsForSuperAdminWithSystemFieldsReadOnly() {
        DataResourceDO resource = resource();
        when(dataResourceService.getByKey(RESOURCE_KEY)).thenReturn(resource);
        when(dataResourceService.listFields(RESOURCE_ID)).thenReturn(List.of(
            resourceField(11L, "email", "邮箱", true),
            resourceField(12L, "createUser", "创建人", false)));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(context(Set.of(7L)));
            holder.when(UserContextHolder::isSuperAdmin).thenReturn(true);

            Map<String, DataFieldPermissionResp> result = service
                .listFieldPermissions(RESOURCE_KEY)
                .stream()
                .collect(Collectors.toMap(DataFieldPermissionResp::getFieldKey,
                    Function.identity()));

            assertThat(result.get("email").getAccess()).isEqualTo(DataFieldAccessEnum.READ_WRITE);
            assertThat(result.get("email").getWritable()).isTrue();
            assertThat(result.get("createUser").getAccess())
                .isEqualTo(DataFieldAccessEnum.READ_ONLY);
            assertThat(result.get("createUser").getWritable()).isFalse();
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void shouldMergeRoleAccessAndNormalizeLegacyWritableForNonWritableField() {
        DataResourceDO resource = resource();
        when(dataResourceService.getByKey(RESOURCE_KEY)).thenReturn(resource);
        List<DataResourceFieldDO> fields = List.of(
            resourceField(11L, "email", "邮箱", true),
            resourceField(12L, "username", "用户名", false),
            resourceField(13L, "description", "描述", false),
            resourceField(14L, "createUser", "创建人", false));
        when(dataResourceService.listFields(RESOURCE_ID)).thenReturn(fields);
        LambdaQueryChainWrapper<RoleDataFieldDO> chain =
            mock(LambdaQueryChainWrapper.class);
        when(chain.in(any(SFunction.class), any(Collection.class))).thenReturn(chain);
        when(chain.list()).thenAnswer(invocation -> List.of(
            roleField(11L, DataFieldAccessEnum.MASK),
            roleField(12L, DataFieldAccessEnum.READ_WRITE),
            roleField(13L, DataFieldAccessEnum.HIDDEN)));
        when(roleDataFieldMapper.lambdaQuery()).thenReturn(chain);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(context(Set.of(7L)));
            holder.when(UserContextHolder::isSuperAdmin).thenReturn(false);

            Map<String, DataFieldPermissionResp> result = service
                .listFieldPermissions(RESOURCE_KEY)
                .stream()
                .collect(Collectors.toMap(DataFieldPermissionResp::getFieldKey,
                    Function.identity()));

            assertThat(result.get("email").getAccess()).isEqualTo(DataFieldAccessEnum.MASK);
            assertThat(result.get("username").getAccess())
                .isEqualTo(DataFieldAccessEnum.READ_ONLY);
            assertThat(result.get("description").getAccess())
                .isEqualTo(DataFieldAccessEnum.HIDDEN);
            assertThat(result.get("createUser").getAccess())
                .isEqualTo(DataFieldAccessEnum.READ_ONLY);
            verify(dataResourceService, times(1)).listFields(RESOURCE_ID);
        }
    }

    @Test
    void shouldTreatNullWritableAsReadOnly() {
        DataResourceFieldDO nullWritable = resourceField(12L, "createUser", "创建人", false);
        nullWritable.setWritable(null);
        when(dataResourceService.getByKey(RESOURCE_KEY)).thenReturn(resource());
        when(dataResourceService.listFields(RESOURCE_ID)).thenReturn(List.of(nullWritable));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(context(Set.of(7L)));
            holder.when(UserContextHolder::isSuperAdmin).thenReturn(true);

            List<DataFieldPermissionResp> result = service.listFieldPermissions(RESOURCE_KEY);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getWritable()).isFalse();
            assertThat(result.get(0).getAccess()).isEqualTo(DataFieldAccessEnum.READ_ONLY);
            verifyNoInteractions(roleDataFieldMapper);
        }
    }

    @Test
    void shouldListDefaultsWhenRolesAreEmpty() {
        when(dataResourceService.getByKey(RESOURCE_KEY)).thenReturn(resource());
        when(dataResourceService.listFields(RESOURCE_ID)).thenReturn(List.of(
            resourceField(11L, "email", "邮箱", true),
            resourceField(12L, "createUser", "创建人", false)));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(context(Set.of()));
            holder.when(UserContextHolder::isSuperAdmin).thenReturn(false);

            Map<String, DataFieldPermissionResp> result = service
                .listFieldPermissions(RESOURCE_KEY)
                .stream()
                .collect(Collectors.toMap(DataFieldPermissionResp::getFieldKey,
                    Function.identity()));

            assertThat(result.get("email").getAccess()).isEqualTo(DataFieldAccessEnum.READ_WRITE);
            assertThat(result.get("createUser").getAccess())
                .isEqualTo(DataFieldAccessEnum.READ_ONLY);
            verifyNoInteractions(roleDataFieldMapper);
        }
    }

    @Test
    void shouldFailClosedWhenRoleContextContainsInvalidRole() {
        UserContext nullRoleContext = context(Set.of(7L));
        nullRoleContext.setRoles(Collections.singleton(null));
        UserContext nullRoleIdContext = context(Set.of(7L));
        nullRoleIdContext.setRoles(Set.of(new RoleContext(null, "role", null)));
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::isSuperAdmin).thenReturn(false);
            holder.when(UserContextHolder::getContext).thenReturn(nullRoleContext);
            assertThatThrownBy(() -> service.listFieldPermissions(RESOURCE_KEY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("上下文缺失");
            holder.when(UserContextHolder::getContext).thenReturn(nullRoleIdContext);
            assertThatThrownBy(() -> service.listFieldPermissions(RESOURCE_KEY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("上下文缺失");
        }
    }

    @Test
    void shouldFailClosedWhenNotLoggedIn() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(false);

            assertThatThrownBy(() -> service.listFieldPermissions(RESOURCE_KEY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("已认证用户");
        }
    }

    @Test
    void shouldFailClosedWhenContextMissing() {
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(null);

            assertThatThrownBy(() -> service.listFieldPermissions(RESOURCE_KEY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("上下文缺失");
        }
    }

    @Test
    void shouldFailClosedWhenResourceMissing() {
        when(dataResourceService.getByKey(RESOURCE_KEY)).thenReturn(null);
        try (MockedStatic<StpUtil> stpUtil = mockStatic(StpUtil.class);
            MockedStatic<UserContextHolder> holder = mockStatic(UserContextHolder.class)) {
            stpUtil.when(StpUtil::isLogin).thenReturn(true);
            holder.when(UserContextHolder::getContext).thenReturn(context(Set.of(7L)));

            assertThatThrownBy(() -> service.listFieldPermissions(RESOURCE_KEY))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("数据资源不存在");
        }
    }

    private DataResourceDO resource() {
        DataResourceDO resource = new DataResourceDO();
        resource.setId(RESOURCE_ID);
        resource.setResourceKey(RESOURCE_KEY);
        return resource;
    }

    private DataResourceFieldDO resourceField(Long id, String fieldKey, String fieldName,
        boolean writable) {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setId(id);
        field.setFieldKey(fieldKey);
        field.setFieldName(fieldName);
        field.setColumnName(fieldKey);
        field.setValueType(DataValueTypeEnum.STRING);
        field.setWritable(writable);
        return field;
    }

    private RoleDataFieldDO roleField(Long fieldId, DataFieldAccessEnum access) {
        RoleDataFieldDO roleField = new RoleDataFieldDO();
        roleField.setRoleId(7L);
        roleField.setResourceFieldId(fieldId);
        roleField.setAccess(access);
        return roleField;
    }

    private UserContext context(Set<Long> roleIds) {
        UserContext context = new UserContext();
        context.setId(1L);
        context.setRoles(roleIds.stream()
            .map(roleId -> new RoleContext(roleId, "role" + roleId, null))
            .collect(Collectors.toSet()));
        return context;
    }

    private UserDetailResp detailResp() {
        UserDetailResp resp = new UserDetailResp();
        resp.setEmail("zhangsan@example.com");
        resp.setPhone("13811111111");
        return resp;
    }

    private DataResourceFieldDO field(String fieldKey, DataMaskTypeEnum maskType) {
        DataResourceFieldDO field = new DataResourceFieldDO();
        field.setFieldKey(fieldKey);
        field.setColumnName(fieldKey);
        field.setValueType(DataValueTypeEnum.STRING);
        field.setMaskType(maskType);
        return field;
    }

    private DataFieldAccessEnum merge(DataFieldAccessEnum... accesses) {
        return ReflectionTestUtils.invokeMethod(service, "mergeAccess", List.of(accesses));
    }
}

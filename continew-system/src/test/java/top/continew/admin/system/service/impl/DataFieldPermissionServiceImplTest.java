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

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataMaskTypeEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.resp.user.UserDetailResp;

import java.util.List;
import java.util.Map;

/**
 * 数据字段权限合并测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataFieldPermissionServiceImplTest {

    private final DataFieldPermissionServiceImpl service =
        new DataFieldPermissionServiceImpl(null, null);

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
    void shouldKeepFieldWhenRoleGrantsReadAccess() {
        UserDetailResp resp = detailResp();
        Map<String, DataResourceFieldDO> fieldMap = Map.of("email", field("email",
            DataMaskTypeEnum.EMAIL));

        ReflectionTestUtils.invokeMethod(service, "applyItem", resp, Map.of("email",
            DataFieldAccessEnum.READ_ONLY), fieldMap, true);

        assertThat(resp.getEmail()).isEqualTo("zhangsan@example.com");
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

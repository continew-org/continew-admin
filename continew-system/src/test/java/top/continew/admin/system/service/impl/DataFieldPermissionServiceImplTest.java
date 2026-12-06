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

import java.util.List;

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

    private DataFieldAccessEnum merge(DataFieldAccessEnum... accesses) {
        return ReflectionTestUtils.invokeMethod(service, "mergeAccess", List.of(accesses));
    }
}

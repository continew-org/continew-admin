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

package top.continew.admin.api.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * 测试实例地址配置解析测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class ApiTestSupportUrlConfigTest {

    @Test
    void shouldRejectConflictingSystemPropertyAndEnvironmentValue() {
        assertThatThrownBy(() -> ApiTestSupport.resolveUrl("api.base-url-2", "API_BASE_URL_2",
            "http://127.0.0.1:18021", "http://127.0.0.1:18022", ""))
            .isInstanceOf(IllegalStateException.class).hasMessageContaining("测试地址配置冲突");
    }

    @Test
    void shouldPreferSystemPropertyAndIgnoreTrailingSlashDifference() {
        assertThat(ApiTestSupport.resolveUrl("api.base-url", "API_BASE_URL",
            "http://127.0.0.1:18021/", "http://127.0.0.1:18021", "http://default"))
            .isEqualTo("http://127.0.0.1:18021/");
        assertThat(ApiTestSupport.resolveUrl("api.base-url", "API_BASE_URL", " ",
            "http://env-value", "http://default")).isEqualTo("http://env-value");
        assertThat(ApiTestSupport.resolveUrl("api.base-url", "API_BASE_URL", null, null,
            "http://default")).isEqualTo("http://default");
    }
}

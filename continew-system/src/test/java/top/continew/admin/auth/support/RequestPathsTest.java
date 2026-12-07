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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 请求路径规范化单元测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class RequestPathsTest {

    @ParameterizedTest
    @ValueSource(strings = {"/system/user", "/system/../system/user", "//system/user",
        "/system//user", "/system/user/", "/system/user;jsessionid=x", "/system;a=b/user",
        "/system/./user", "/%2Fsystem/user", "/%2Fsystem%2Fuser", "/%73ystem/user",
        "/system/%2e%2e/system/user", "/a/b/../../system/user", "/../system/user",
        "/system/user;a=/;b", "/system%2Fuser"})
    void shouldCollapseVariantsToCanonicalPath(String raw) {
        assertEquals("/system/user", RequestPaths.normalize(raw));
    }

    @Test
    void shouldKeepLiteralPlusAndDecodeUtf8() {
        assertEquals("/file/a+b", RequestPaths.normalize("/file/a+b"));
        assertEquals("/file/中文", RequestPaths.normalize("/file/%E4%B8%AD%E6%96%87"));
    }

    @Test
    void shouldReturnRootForEmptyOrDotOnlyPaths() {
        assertEquals("/", RequestPaths.normalize("/"));
        assertEquals("/", RequestPaths.normalize(""));
        assertEquals("/", RequestPaths.normalize("/./.."));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/system/%zz", "/system/%2", "/system/%"})
    void shouldRejectMalformedPercentEncoding(String raw) {
        assertNull(RequestPaths.normalize(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/system/user%3Bjsessionid=x", "/system%3Buser", "/system%3buser"})
    void shouldRejectEncodedSemicolon(String raw) {
        assertNull(RequestPaths.normalize(raw));
    }
}

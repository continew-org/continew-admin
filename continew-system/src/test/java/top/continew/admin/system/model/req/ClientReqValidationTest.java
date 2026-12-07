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

package top.continew.admin.system.model.req;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import top.continew.starter.auth.refresh.token.enums.RefreshTokenModeEnum;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * 客户端请求参数中访问边界字段的校验单元测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class ClientReqValidationTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void baselineRequestShouldHaveNoViolation() {
        assertTrue(violatedProperties(validReq()).isEmpty());
    }

    @Test
    void shouldRequireName() {
        ClientReq req = validReq();
        req.setName(" ");

        assertTrue(violatedProperties(req).contains("name"));
    }

    @Test
    void shouldLimitNameTo50Characters() {
        ClientReq req = validReq();
        req.setName("a".repeat(50));
        assertFalse(violatedProperties(req).contains("name"));

        req.setName("a".repeat(51));
        assertTrue(violatedProperties(req).contains("name"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"admin-pc", "a", "0app", "mini-program-2"})
    void shouldAcceptValidClientKey(String clientKey) {
        ClientReq req = validReq();
        req.setClientKey(clientKey);

        assertFalse(violatedProperties(req).contains("clientKey"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"-admin", "Admin", "admin_pc", "admin pc", "管理端",
        "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"})
    void shouldRejectInvalidClientKey(String clientKey) {
        ClientReq req = validReq();
        req.setClientKey(clientKey);

        assertTrue(violatedProperties(req).contains("clientKey"));
    }

    @Test
    void shouldAllowEmptyClientKeyAsUnset() {
        ClientReq req = validReq();
        req.setClientKey("");

        assertFalse(violatedProperties(req).contains("clientKey"));
    }

    @Test
    void shouldLimitEachBoundaryListTo50Items() {
        List<String> fifty = IntStream.range(0, 50).mapToObj(i -> "/p" + i).toList();
        List<String> fiftyOne = IntStream.range(0, 51).mapToObj(i -> "/p" + i).toList();
        ClientReq req = validReq();
        req.setAccessPath(fifty);
        req.setDenyPath(fifty);
        req.setIpWhitelist(Collections.emptyList());
        Set<String> violated = violatedProperties(req);
        assertFalse(violated.contains("accessPath") || violated.contains("denyPath")
            || violated.contains("ipWhitelist"));

        req.setAccessPath(fiftyOne);
        req.setDenyPath(fiftyOne);
        req.setIpWhitelist(fiftyOne);
        violated = violatedProperties(req);
        assertTrue(violated.containsAll(Set.of("accessPath", "denyPath", "ipWhitelist")));
    }

    // 全部必填字段合法的基线请求：各用例只改动目标字段，违规只可能来自该字段
    private ClientReq validReq() {
        ClientReq req = new ClientReq();
        req.setName("管理后台");
        req.setClientType("PC");
        req.setAuthType(List.of("ACCOUNT"));
        req.setActiveTimeout(1800L);
        req.setTimeout(86400L);
        req.setRefreshTokenTimeout(2_592_000L);
        req.setRefreshTokenIdleTimeout(0L);
        req.setRefreshTokenMode(RefreshTokenModeEnum.COOKIE);
        req.setIsConcurrent(true);
        req.setMaxLoginCount(-1);
        return req;
    }

    private Set<String> violatedProperties(ClientReq req) {
        return validator.validate(req)
            .stream()
            .map(ConstraintViolation::getPropertyPath)
            .map(Object::toString)
            .collect(Collectors.toSet());
    }
}

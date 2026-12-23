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

package top.continew.admin.system.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;

import java.util.stream.Stream;

/**
 * 菜单权限变更判断工具测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuPermissionChangeUtilsTest {

    @ParameterizedTest
    @MethodSource("permissionAffectingCases")
    void shouldDetectEffectivePermissionChange(String oldPermission,
        DisEnableStatusEnum oldStatus,
        String newPermission,
        DisEnableStatusEnum newStatus,
        boolean expected) {
        MenuDO oldMenu = oldMenu(oldPermission, oldStatus);
        MenuReq req = new MenuReq();
        req.setPermission(newPermission);
        req.setStatus(newStatus);

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu))
            .isEqualTo(expected);
    }

    static Stream<Arguments> permissionAffectingCases() {
        return Stream.of(
            Arguments.of("system:list", DisEnableStatusEnum.ENABLE, null, null, false),
            Arguments.of("system:list", DisEnableStatusEnum.DISABLE, "system:list", null, false),
            Arguments.of("system:list", DisEnableStatusEnum.ENABLE, "system:update", null, true),
            Arguments.of("system:list", DisEnableStatusEnum.ENABLE, "", null, true),
            Arguments.of(null, DisEnableStatusEnum.ENABLE, "", null, true),
            Arguments.of("system:list", DisEnableStatusEnum.ENABLE, "system:list",
                DisEnableStatusEnum.DISABLE, true));
    }

    @Test
    void shouldIgnoreMissingArguments() {
        MenuReq req = new MenuReq();

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(null,
            oldMenu("system:list", DisEnableStatusEnum.ENABLE))).isFalse();
        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, null)).isFalse();
    }

    private static MenuDO oldMenu(String permission, DisEnableStatusEnum status) {
        MenuDO oldMenu = new MenuDO();
        oldMenu.setPermission(permission);
        oldMenu.setStatus(status);
        return oldMenu;
    }
}

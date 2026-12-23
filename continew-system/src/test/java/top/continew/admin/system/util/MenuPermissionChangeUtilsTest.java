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
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;

/**
 * 菜单权限变更判断工具测试
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MenuPermissionChangeUtilsTest {

    @Test
    void shouldTreatOmittedPermissionAndStatusAsUnchanged() {
        MenuDO oldMenu = oldMenu("system:list", DisEnableStatusEnum.ENABLE);
        MenuReq req = new MenuReq();

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu)).isFalse();
    }

    @Test
    void shouldDetectPermissionChange() {
        MenuDO oldMenu = oldMenu("system:list", DisEnableStatusEnum.ENABLE);
        MenuReq req = new MenuReq();
        req.setPermission("system:update");

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu)).isTrue();
    }

    @Test
    void shouldDetectPermissionClear() {
        MenuDO oldMenu = oldMenu("system:list", DisEnableStatusEnum.ENABLE);
        MenuReq req = new MenuReq();
        req.setPermission("");

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu)).isTrue();
    }

    @Test
    void shouldDetectPermissionClearWhenOldPermissionIsNull() {
        MenuDO oldMenu = oldMenu(null, DisEnableStatusEnum.ENABLE);
        MenuReq req = new MenuReq();
        req.setPermission("");

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu)).isTrue();
    }

    @Test
    void shouldDetectStatusChange() {
        MenuDO oldMenu = oldMenu("system:list", DisEnableStatusEnum.ENABLE);
        MenuReq req = new MenuReq();
        req.setPermission("system:list");
        req.setStatus(DisEnableStatusEnum.DISABLE);

        assertThat(MenuPermissionChangeUtils.isPermissionAffecting(req, oldMenu)).isTrue();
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

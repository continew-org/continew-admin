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

import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.req.MenuReq;

import java.util.Objects;

/**
 * 菜单权限变更判断工具
 *
 * @author Charles7c
 * @since 5.0.0
 */
public final class MenuPermissionChangeUtils {

    /**
     * 工具类禁止实例化。
     */
    private MenuPermissionChangeUtils() {
    }

    /**
     * 判断菜单修改是否会影响已授权角色的有效权限
     *
     * @param req     菜单修改请求参数
     * @param oldMenu 修改前菜单
     * @return 是否影响有效权限
     */
    public static boolean isPermissionAffecting(MenuReq req, MenuDO oldMenu) {
        if (req == null || oldMenu == null) {
            return false;
        }
        String effectivePermission = req.getPermission() == null
            ? oldMenu.getPermission()
            : req.getPermission();
        DisEnableStatusEnum effectiveStatus = req.getStatus() == null
            ? oldMenu.getStatus()
            : req.getStatus();
        return !Objects.equals(oldMenu.getPermission(), effectivePermission)
            || !Objects.equals(oldMenu.getStatus(), effectiveStatus);
    }
}

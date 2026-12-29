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

package top.continew.admin.config.satoken;

import cn.dev33.satoken.stp.StpInterface;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;

import java.util.ArrayList;
import java.util.List;

/**
 * Sa-Token 权限认证实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
public class SaTokenPermissionImpl implements StpInterface {

    @Override
    public List<String> getPermissionList(Object loginId, String loginType) {
        return new ArrayList<>(requireContext().getPermissions());
    }

    @Override
    public List<String> getRoleList(Object loginId, String loginType) {
        return new ArrayList<>(requireContext().getRoleCodes());
    }

    /**
     * 获取当前登录用户上下文，缺失时抛出数据权限上下文异常。
     *
     * @return 用户上下文
     */
    private static UserContext requireContext() {
        UserContext userContext = UserContextHolder.getContext();
        if (userContext == null || userContext.getId() == null) {
            throw AdminMessages.business("system.dataPermission.contextMissing");
        }
        return userContext;
    }
}

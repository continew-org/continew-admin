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

package top.continew.admin.auth.api;

import top.continew.admin.common.api.auth.AuthAccount;
import top.continew.admin.system.model.entity.user.UserDO;

/**
 * 系统用户账号快照。
 *
 * @param user 系统用户
 * @author KAI
 * @since 5.0.0
 */
public record SysUserAccount(UserDO user) implements AuthAccount {

    @Override
    public Long getId() {
        return this.user.getId();
    }

    @Override
    public String getUsername() {
        return this.user.getUsername();
    }

    @Override
    public String getNickname() {
        return this.user.getNickname();
    }

    @Override
    public Object getCredentialVersion() {
        return this.user.getPwdResetTime();
    }
}

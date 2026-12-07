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

package top.continew.admin.common.api.auth;

import top.continew.admin.common.context.UserContext;
import top.continew.starter.core.exception.BusinessException;

/**
 * 账号体系提供者。
 *
 * <p>一个账号体系（一张用户表）对应一个实现，注册为 Spring Bean 即生效。登录签发、刷新令牌和锁内复查
 * 都通过它读取账号状态与权限，核心认证链路不感知具体的用户表。账号类型须由字母、数字和下划线组成，
 * 且以字母开头，不能重复。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
public interface AccountProvider {

    /**
     * 获取账号类型
     *
     * @return 账号类型，同时作为客户端配置的账号类型取值
     */
    String getAccountType();

    /**
     * 获取账号类型的展示名称
     *
     * @return 客户端配置页的选项文案，默认为账号类型
     */
    default String getLabel() {
        return this.getAccountType();
    }

    /**
     * 按 ID 重新加载账号并复查状态
     *
     * <p>在租户上下文内加载，账号被禁用、所属组织不可用等不可登录的情况抛出业务异常，
     * 刷新令牌时该异常会被转换为 401 并撤销会话。</p>
     *
     * @param accountId 账号 ID
     * @param tenantId  登录所属租户 ID，未启用租户时为空
     * @return 账号快照，账号不存在时返回 {@code null}
     * @throws BusinessException 账号状态不允许登录
     */
    AuthAccount reload(Long accountId, Long tenantId);

    /**
     * 构建权限与角色上下文
     *
     * <p>每次登录与刷新都会重新构建，权限变更因此在刷新后生效。账号 ID、用户名、昵称、账号类型与租户 ID
     * 由认证服务统一写入，这里只需填充账号体系自有的字段。</p>
     *
     * @param account  本 provider 的 {@link #reload} 返回的账号快照
     * @param tenantId 登录所属租户 ID，未启用租户时为空
     * @return 用户上下文
     */
    UserContext buildContext(AuthAccount account, Long tenantId);
}

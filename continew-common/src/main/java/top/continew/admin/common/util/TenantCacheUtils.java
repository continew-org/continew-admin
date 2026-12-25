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

package top.continew.admin.common.util;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

/**
 * 租户缓存工具
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class TenantCacheUtils {

    /**
     * 无租户上下文时的缓存标识
     */
    private static final Long NO_TENANT_ID = -1L;

    /**
     * 获取当前租户缓存标识
     *
     * @return 当前租户 ID，无租户上下文时为 -1
     * @since 5.0.0
     */
    public static Long currentTenantId() {
        Long tenantId = TenantContextHolder.getTenantId();
        return tenantId == null ? NO_TENANT_ID : tenantId;
    }
}

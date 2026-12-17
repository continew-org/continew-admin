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

package top.continew.admin.system.service;

import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 数据字段权限业务接口
 *
 * @author Charles7c
 * @since 5.0.0
 */
public interface DataFieldPermissionService {

    /**
     * 查询字段访问权限映射
     *
     * @param resourceId 资源 ID
     * @param roleIds    角色 ID 列表
     * @return 字段标识和访问权限映射
     */
    Map<String, DataFieldAccessEnum> getAccessMap(Long resourceId, Collection<Long> roleIds);

    /**
     * 查询当前登录主体在指定资源的有效字段权限
     *
     * @param resourceKey 资源标识
     * @return 有效字段权限列表
     */
    List<DataFieldPermissionResp> listFieldPermissions(String resourceKey);

    /**
     * 按字段权限处理响应数据，未配置访问权限的字段按脱敏类型脱敏
     *
     * @param resourceKey 资源标识
     * @param list        响应数据
     */
    default void apply(String resourceKey, Collection<?> list) {
        this.apply(resourceKey, list, true);
    }

    /**
     * 按字段权限处理响应数据
     *
     * @param resourceKey   资源标识
     * @param list          响应数据
     * @param maskByDefault 未配置访问权限时是否按字段脱敏类型脱敏
     */
    void apply(String resourceKey, Collection<?> list, boolean maskByDefault);

    /**
     * 按字段权限处理文本值
     *
     * @param field 字段信息
     * @param value 原值
     * @return 处理后的值
     */
    String mask(DataResourceFieldDO field, String value);
}

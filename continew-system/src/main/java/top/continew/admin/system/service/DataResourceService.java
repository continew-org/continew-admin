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

import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.resp.data.DataResourceResp;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 数据资源业务接口
 *
 * @author Charles7c
 * @since 5.0.0
 */
public interface DataResourceService {

    /**
     * 查询资源列表
     *
     * @return 资源列表
     */
    List<DataResourceResp> list();

    /**
     * 根据资源标识查询
     *
     * @param resourceKey 资源标识
     * @return 资源信息
     */
    DataResourceDO getByKey(String resourceKey);

    /**
     * 根据 ID 查询
     *
     * @param id ID
     * @return 资源信息
     */
    DataResourceDO getById(Long id);

    /**
     * 查询资源字段列表
     *
     * @param resourceId 资源 ID
     * @return 字段列表
     */
    List<DataResourceFieldDO> listFields(Long resourceId);

    /**
     * 查询资源字段映射
     *
     * @param resourceId 资源 ID
     * @return 字段映射
     */
    Map<String, DataResourceFieldDO> mapFields(Long resourceId);

    /**
     * 根据 ID 列表查询资源字段
     *
     * @param ids 字段 ID 列表
     * @return 字段列表
     */
    List<DataResourceFieldDO> listFieldsByIds(Collection<Long> ids);
}

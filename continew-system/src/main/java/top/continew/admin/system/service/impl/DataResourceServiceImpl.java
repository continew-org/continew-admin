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

package top.continew.admin.system.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.mapper.data.DataResourceFieldMapper;
import top.continew.admin.system.mapper.data.DataResourceMapper;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.resp.data.DataResourceFieldResp;
import top.continew.admin.system.model.resp.data.DataResourceResp;
import top.continew.admin.system.service.DataResourceService;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 数据资源业务实现
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class DataResourceServiceImpl implements DataResourceService {

    private final DataResourceMapper baseMapper;
    private final DataResourceFieldMapper fieldMapper;

    @Override
    public List<DataResourceResp> list() {
        List<DataResourceDO> resources = baseMapper.lambdaQuery()
            .eq(DataResourceDO::getStatus, DisEnableStatusEnum.ENABLE)
            .orderByAsc(DataResourceDO::getSort)
            .orderByAsc(DataResourceDO::getId)
            .list();
        if (CollUtil.isEmpty(resources)) {
            return Collections.emptyList();
        }
        List<Long> resourceIds = resources.stream().map(DataResourceDO::getId).toList();
        Map<Long, List<DataResourceFieldDO>> fieldMap = fieldMapper.lambdaQuery()
            .in(DataResourceFieldDO::getResourceId, resourceIds)
            .eq(DataResourceFieldDO::getStatus, DisEnableStatusEnum.ENABLE)
            .orderByAsc(DataResourceFieldDO::getSort)
            .list()
            .stream()
            .collect(Collectors.groupingBy(DataResourceFieldDO::getResourceId));
        return resources.stream().map(resource -> {
            DataResourceResp resp = BeanUtil.toBean(resource, DataResourceResp.class);
            List<DataResourceFieldDO> fields = fieldMap.getOrDefault(resource.getId(), Collections
                .emptyList());
            resp.setFields(BeanUtil.copyToList(fields, DataResourceFieldResp.class));
            return resp;
        }).toList();
    }

    @Override
    public DataResourceDO getByKey(String resourceKey) {
        return baseMapper.lambdaQuery()
            .eq(DataResourceDO::getResourceKey, resourceKey)
            .eq(DataResourceDO::getStatus, DisEnableStatusEnum.ENABLE)
            .one();
    }

    @Override
    public DataResourceDO getById(Long id) {
        return baseMapper.selectById(id);
    }

    @Override
    public List<DataResourceFieldDO> listFields(Long resourceId) {
        return fieldMapper.lambdaQuery()
            .eq(DataResourceFieldDO::getResourceId, resourceId)
            .eq(DataResourceFieldDO::getStatus, DisEnableStatusEnum.ENABLE)
            .orderByAsc(DataResourceFieldDO::getSort)
            .list();
    }

    @Override
    public Map<String, DataResourceFieldDO> mapFields(Long resourceId) {
        return this.listFields(resourceId)
            .stream()
            .collect(Collectors.toMap(DataResourceFieldDO::getFieldKey, Function.identity(),
                (a, b) -> a));
    }

    @Override
    public List<DataResourceFieldDO> listFieldsByIds(Collection<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return Collections.emptyList();
        }
        return fieldMapper.selectByIds(ids);
    }
}

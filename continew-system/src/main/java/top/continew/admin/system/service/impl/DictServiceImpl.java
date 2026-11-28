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

import cn.hutool.core.util.ObjectUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.mapper.DictMapper;
import top.continew.admin.system.model.entity.DictDO;
import top.continew.admin.system.model.query.DictQuery;
import top.continew.admin.system.model.req.DictReq;
import top.continew.admin.system.model.resp.DictResp;
import top.continew.admin.system.service.DictItemCache;
import top.continew.admin.system.service.DictItemService;
import top.continew.admin.system.service.DictService;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;

import java.util.List;
import java.util.Optional;

/**
 * 字典业务实现
 *
 * @author Charles7c
 * @since 1.2.0
 */
@Service
@RequiredArgsConstructor
public class DictServiceImpl
    extends BaseServiceImpl<DictMapper, DictDO, DictResp, DictResp, DictQuery, DictReq>
    implements DictService {

    private final DictItemService dictItemService;
    private final DictItemCache itemCache;

    @Override
    public void beforeCreate(DictReq req) {
        this.checkNameRepeat(req.getName(), null);
        this.checkCodeRepeat(req.getCode(), null);
    }

    @Override
    public void beforeUpdate(DictReq req, Long id) {
        this.checkNameRepeat(req.getName(), id);
        DictDO oldDict = super.getById(id);
        AdminMessages.check(ObjectUtil.notEqual(req.getCode(), oldDict.getCode()),
            "system.dict.codeImmutable");
    }

    @Override
    protected void afterCreate(DictReq req, DictDO entity) {
        itemCache.evict(entity.getCode());
    }

    @Override
    protected void afterUpdate(DictReq req, DictDO entity) {
        itemCache.evict(entity.getCode());
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        List<DictDO> dicts = baseMapper.lambdaQuery()
            .select(DictDO::getName, DictDO::getIsSystem)
            .in(DictDO::getId, ids)
            .list();
        Optional<DictDO> isSystemData = dicts.stream().filter(DictDO::getIsSystem).findFirst();
        AdminMessages.check(isSystemData.isPresent(), "system.dict.builtInDelete",
            isSystemData.orElseGet(DictDO::new)
                .getName());
        dictItemService.deleteByDictIds(ids);
    }

    @Override
    public List<LabelValueResp> listEnumDict() {
        List<String> enumDictNames = dictItemService.listEnumDictNames();
        return CollUtils.mapToList(enumDictNames, name -> new LabelValueResp(name, name));
    }

    /**
     * 检查名称是否重复
     *
     * @param name 名称
     * @param id   ID
     */
    private void checkNameRepeat(String name, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(DictDO::getName, name)
            .ne(id != null, DictDO::getId, id)
            .exists(), "system.dict.nameDuplicate", name);
    }

    /**
     * 检查编码是否重复
     *
     * @param code 编码
     * @param id   ID
     */
    private void checkCodeRepeat(String code, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(DictDO::getCode, code)
            .ne(id != null, DictDO::getId, id)
            .exists(), "system.dict.codeDuplicate", code);
    }
}

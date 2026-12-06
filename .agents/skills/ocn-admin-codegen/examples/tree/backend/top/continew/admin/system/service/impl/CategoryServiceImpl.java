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

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.system.mapper.CategoryMapper;
import top.continew.admin.system.model.entity.CategoryDO;
import top.continew.admin.system.model.query.CategoryQuery;
import top.continew.admin.system.model.req.CategoryReq;
import top.continew.admin.system.model.resp.CategoryResp;
import top.continew.admin.system.service.CategoryService;
import top.continew.starter.core.util.validation.CheckUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 分类业务实现
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class CategoryServiceImpl extends
    BaseServiceImpl<CategoryMapper, CategoryDO, CategoryResp, CategoryResp, CategoryQuery, CategoryReq>
    implements CategoryService {

    @Override
    public void beforeCreate(CategoryReq req) {
        this.normalizeParent(req);
        this.checkParent(null, req.getParentId());
        this.checkNameRepeat(req.getName(), req.getParentId(), null);
    }

    @Override
    public void beforeUpdate(CategoryReq req, Long id) {
        this.normalizeParent(req);
        this.checkParent(id, req.getParentId());
        this.checkNameRepeat(req.getName(), req.getParentId(), id);
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        long childCount = baseMapper.lambdaQuery().in(CategoryDO::getParentId, ids).count();
        CheckUtils.throwIf(childCount > 0, "存在下级分类，不允许删除");
    }

    // 根节点统一用 0，避免实体写入 null 触发数据库非空约束
    private void normalizeParent(CategoryReq req) {
        if (req.getParentId() == null) {
            req.setParentId(0L);
        }
    }

    // 父级必须存在，且不能是自己或自己的后代
    private void checkParent(Long id, Long parentId) {
        if (parentId == null || parentId == 0) {
            return;
        }
        CheckUtils.throwIfEqual(id, parentId, "上级分类不能是自己");
        Set<Long> visited = new HashSet<>();
        Long cursor = parentId;
        while (cursor != null && cursor != 0) {
            CheckUtils.throwIf(!visited.add(cursor), "上级分类存在循环引用");
            CheckUtils.throwIfEqual(id, cursor, "上级分类不能是自己的下级");
            CategoryDO parent = baseMapper.selectById(cursor);
            CheckUtils.throwIfNull(parent, "上级分类不存在");
            cursor = parent.getParentId();
        }
    }

    // 同级下名称不能重复
    private void checkNameRepeat(String name, Long parentId, Long id) {
        long count = baseMapper.lambdaQuery()
            .eq(CategoryDO::getName, name)
            .eq(CategoryDO::getParentId, parentId == null ? 0L : parentId)
            .ne(id != null, CategoryDO::getId, id)
            .count();
        CheckUtils.throwIf(count > 0, "同级下已存在名称为 [{}] 的分类", name);
    }
}

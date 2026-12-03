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
import cn.hutool.core.bean.copier.CopyOptions;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.system.mapper.OrderItemMapper;
import top.continew.admin.system.mapper.OrderMapper;
import top.continew.admin.system.model.entity.OrderDO;
import top.continew.admin.system.model.entity.OrderItemDO;
import top.continew.admin.system.model.query.OrderQuery;
import top.continew.admin.system.model.req.OrderItemReq;
import top.continew.admin.system.model.req.OrderReq;
import top.continew.admin.system.model.resp.OrderDetailResp;
import top.continew.admin.system.model.resp.OrderItemResp;
import top.continew.admin.system.model.resp.OrderResp;
import top.continew.admin.system.service.OrderService;
import top.continew.starter.core.util.validation.CheckUtils;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 订单业务实现
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class OrderServiceImpl extends
    BaseServiceImpl<OrderMapper, OrderDO, OrderResp, OrderDetailResp, OrderQuery, OrderReq>
    implements OrderService {

    private final OrderItemMapper orderItemMapper;

    @Override
    public OrderDetailResp get(Long id) {
        OrderDetailResp detail = super.get(id);
        if (detail == null) {
            return null;
        }
        List<OrderItemDO> items = orderItemMapper.selectList(Wrappers.<OrderItemDO>lambdaQuery()
            .eq(OrderItemDO::getOrderId, id)
            .orderByAsc(OrderItemDO::getSort, OrderItemDO::getId));
        detail.setItems(
            items.stream().map(item -> BeanUtil.toBean(item, OrderItemResp.class)).toList());
        return detail;
    }

    @Override
    public void afterCreate(OrderReq req, OrderDO entity) {
        this.saveItems(req.getItems(), entity.getId());
    }

    @Override
    public void afterUpdate(OrderReq req, OrderDO entity) {
        this.syncItems(req.getItems(), entity.getId());
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        orderItemMapper
            .delete(Wrappers.<OrderItemDO>lambdaQuery().in(OrderItemDO::getOrderId, ids));
    }

    // 新建时按数组顺序写入明细，排序值由下标生成
    private void saveItems(List<OrderItemReq> items, Long orderId) {
        if (CollUtil.isEmpty(items)) {
            return;
        }
        for (int i = 0; i < items.size(); i++) {
            OrderItemDO item = BeanUtil.toBean(items.get(i), OrderItemDO.class);
            item.setId(null);
            item.setOrderId(orderId);
            item.setSort(i + 1);
            orderItemMapper.insert(item);
        }
    }

    // 更新时按子表 id 做增删改，请求里的 id 必须属于当前主表
    private void syncItems(List<OrderItemReq> items, Long orderId) {
        if (items == null) {
            return;
        }
        List<OrderItemDO> existing = orderItemMapper.selectList(Wrappers.<OrderItemDO>lambdaQuery()
            .eq(OrderItemDO::getOrderId, orderId));
        Map<Long, OrderItemDO> existingMap = existing.stream()
            .collect(Collectors.toMap(OrderItemDO::getId, Function.identity()));
        Set<Long> keepIds = items.stream()
            .map(OrderItemReq::getId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        CheckUtils.throwIf(!existingMap.keySet().containsAll(keepIds), "明细不存在或不属于当前订单");
        List<Long> removeIds =
            existingMap.keySet().stream().filter(id -> !keepIds.contains(id)).toList();
        if (CollUtil.isNotEmpty(removeIds)) {
            orderItemMapper.deleteByIds(removeIds);
        }
        for (int i = 0; i < items.size(); i++) {
            OrderItemReq itemReq = items.get(i);
            OrderItemDO item =
                itemReq.getId() == null ? new OrderItemDO() : existingMap.get(itemReq.getId());
            BeanUtil.copyProperties(itemReq, item, CopyOptions.create().ignoreNullValue());
            item.setOrderId(orderId);
            item.setSort(i + 1);
            if (item.getId() == null) {
                orderItemMapper.insert(item);
            } else {
                orderItemMapper.updateById(item);
            }
        }
    }
}

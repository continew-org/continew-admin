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

package top.continew.admin.system.model.resp;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import top.continew.admin.common.base.model.resp.BaseResp;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * 订单明细响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "订单明细响应参数")
public class OrderItemResp extends BaseResp {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 商品名称
     */
    @Schema(description = "商品名称", example = "键盘")
    private String productName;

    /**
     * 数量
     */
    @Schema(description = "数量", example = "1")
    private Integer quantity;

    /**
     * 单价
     */
    @Schema(description = "单价", example = "99.00")
    private BigDecimal price;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "1")
    private Integer sort;
}

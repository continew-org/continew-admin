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
import top.continew.admin.common.base.model.resp.BaseDetailResp;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import java.io.Serial;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单详情响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "订单详情响应参数")
public class OrderDetailResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 订单号
     */
    @Schema(description = "订单号", example = "SO202601010001")
    private String orderNo;

    /**
     * 客户名称
     */
    @Schema(description = "客户名称", example = "张三")
    private String customerName;

    /**
     * 下单时间
     */
    @Schema(description = "下单时间", example = "2026-01-01 08:00:00", type = "string")
    private LocalDateTime orderTime;

    /**
     * 订单金额
     */
    @Schema(description = "订单金额", example = "99.00")
    private BigDecimal amount;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 订单明细
     */
    @Schema(description = "订单明细")
    private List<OrderItemResp> items;
}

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

package top.continew.admin.system.model.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.enums.DisEnableStatusEnum;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 订单创建或修改请求参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "订单创建或修改请求参数")
public class OrderReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 订单号
     */
    @Schema(description = "订单号", example = "SO202601010001")
    @NotBlank(message = "订单号不能为空")
    @Length(max = 32, message = "订单号长度不能超过 {max} 个字符")
    private String orderNo;

    /**
     * 客户名称
     */
    @Schema(description = "客户名称", example = "张三")
    @NotBlank(message = "客户名称不能为空")
    @Length(max = 64, message = "客户名称长度不能超过 {max} 个字符")
    private String customerName;

    /**
     * 下单时间
     */
    @Schema(description = "下单时间", example = "2026-01-01 08:00:00", type = "string")
    @NotNull(message = "下单时间不能为空")
    private LocalDateTime orderTime;

    /**
     * 订单金额
     */
    @Schema(description = "订单金额", example = "99.00")
    @NotNull(message = "订单金额不能为空")
    @DecimalMin(value = "0", message = "订单金额不能小于 0")
    private BigDecimal amount;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    @NotNull(message = "状态不能为空")
    private DisEnableStatusEnum status;

    /**
     * 订单明细
     */
    @Schema(description = "订单明细")
    @Valid
    @NotEmpty(message = "订单明细不能为空")
    private List<OrderItemReq> items;
}

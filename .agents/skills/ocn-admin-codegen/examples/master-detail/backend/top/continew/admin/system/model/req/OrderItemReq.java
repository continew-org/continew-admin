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

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

/**
 * 订单明细创建或修改请求参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "订单明细创建或修改请求参数")
public class OrderItemReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 明细 ID（新建时为空）
     */
    @Schema(description = "明细 ID（新建时为空）", example = "1")
    private Long id;

    /**
     * 商品名称
     */
    @Schema(description = "商品名称", example = "键盘")
    @NotBlank(message = "商品名称不能为空")
    @Length(max = 128, message = "商品名称长度不能超过 {max} 个字符")
    private String productName;

    /**
     * 数量
     */
    @Schema(description = "数量", example = "1")
    @NotNull(message = "数量不能为空")
    @Min(value = 1, message = "数量最小值为 1")
    private Integer quantity;

    /**
     * 单价
     */
    @Schema(description = "单价", example = "99.00")
    @NotNull(message = "单价不能为空")
    @DecimalMin(value = "0", message = "单价不能小于 0")
    private BigDecimal price;
}

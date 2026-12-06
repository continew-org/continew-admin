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

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;

/**
 * 字典项创建或修改请求参数
 *
 * @author Charles7c
 * @since 1.2.0
 */
@Data
@Schema(description = "字典项创建或修改请求参数")
public class DictItemReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 标签
     */
    @Schema(description = "标签", example = "通知")
    @NotBlank(message = "{validation.dict.label.required}")
    @Length(max = 30, message = "{validation.dict.label.maxLength}")
    private String label;

    /**
     * 英文标签
     */
    @Schema(description = "英文标签（更新时省略或 null 保留原值，空串清除）", example = "Notification", nullable = true)
    @Length(max = 100, message = "{validation.dict.labelEn.maxLength}")
    private String labelEn;

    /**
     * 值
     */
    @Schema(description = "值", example = "1")
    @NotBlank(message = "{validation.dict.value.required}")
    @Length(max = 30, message = "{validation.dict.value.maxLength}")
    private String value;

    /**
     * 标签颜色
     */
    @Schema(description = "标签颜色", example = "blue")
    @Length(max = 30, message = "{validation.dict.labelColor.maxLength}")
    private String color;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "1")
    @Min(value = 1, message = "{validation.sort.min}")
    private Integer sort;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "通知描述信息")
    @Length(max = 200, message = "{validation.description.maxLength}")
    private String description;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 所属字典
     */
    @Schema(description = "所属字典", example = "1")
    @NotNull(message = "{validation.dict.parent.required}")
    private Long dictId;

    /**
     * 去除译文首尾空白，保留 null（未提交）与空串（清除）的区别。
     *
     * @param labelEn 英文标签
     * @since 5.0.0
     */
    public void setLabelEn(String labelEn) {
        this.labelEn = labelEn == null ? null : labelEn.strip();
    }
}

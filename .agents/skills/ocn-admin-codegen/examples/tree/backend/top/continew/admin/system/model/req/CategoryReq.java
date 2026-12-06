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
 * 分类创建或修改请求参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@Schema(description = "分类创建或修改请求参数")
public class CategoryReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 上级分类 ID（0：根节点）
     */
    @Schema(description = "上级分类 ID（0：根节点）", example = "0")
    @NotNull(message = "上级分类不能为空")
    private Long parentId;

    /**
     * 名称
     */
    @Schema(description = "名称", example = "数码产品")
    @NotBlank(message = "名称不能为空")
    @Length(max = 64, message = "名称长度不能超过 {max} 个字符")
    private String name;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "999")
    @NotNull(message = "排序不能为空")
    @Min(value = 1, message = "排序最小值为 1")
    private Integer sort;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    @NotNull(message = "状态不能为空")
    private DisEnableStatusEnum status;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "数码产品分类")
    @Length(max = 200, message = "描述长度不能超过 {max} 个字符")
    private String description;

    /**
     * 封面图片 URL
     */
    @Schema(description = "封面图片 URL", example = "/file/cover.png")
    @Length(max = 512, message = "封面图片 URL 长度不能超过 {max} 个字符")
    private String coverUrl;
}

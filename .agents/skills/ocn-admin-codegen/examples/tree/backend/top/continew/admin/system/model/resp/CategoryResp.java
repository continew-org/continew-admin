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
import top.continew.starter.extension.crud.annotation.TreeField;

import java.io.Serial;

/**
 * 分类响应参数
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Data
@TreeField(value = "id", nameKey = "name")
@Schema(description = "分类响应参数")
public class CategoryResp extends BaseDetailResp {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 上级分类 ID（0：根节点）
     */
    @Schema(description = "上级分类 ID（0：根节点）", example = "0")
    private Long parentId;

    /**
     * 名称
     */
    @Schema(description = "名称", example = "数码产品")
    private String name;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "999")
    private Integer sort;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "数码产品分类")
    private String description;

    /**
     * 封面图片 URL
     */
    @Schema(description = "封面图片 URL", example = "/file/cover.png")
    private String coverUrl;
}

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
import top.continew.admin.system.enums.MenuTypeEnum;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.io.Serial;
import java.io.Serializable;

/**
 * 菜单创建或修改请求参数
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Data
@Schema(description = "菜单创建或修改请求参数")
public class MenuReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 类型
     */
    @Schema(description = "类型", example = "2")
    @NotNull(message = "{validation.type.invalid}")
    private MenuTypeEnum type;

    /**
     * 图标
     */
    @Schema(description = "图标", example = "user")
    @Length(max = 50, message = "{validation.menu.icon.maxLength}")
    private String icon;

    /**
     * 标题
     */
    @Schema(description = "标题", example = "用户管理")
    @NotBlank(message = "{validation.title.required}")
    @Length(max = 30, message = "{validation.title.maxLength}")
    private String title;

    /**
     * 英文标题
     */
    @Schema(description = "英文标题（更新时省略或 null 保留原值，空串清除）", example = "User Management",
        nullable = true)
    @Length(max = 100, message = "{validation.menu.titleEn.maxLength}")
    private String titleEn;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "1")
    @NotNull(message = "{validation.sort.required}")
    @Min(value = 1, message = "{validation.sort.min}")
    private Integer sort;

    /**
     * 权限标识
     */
    @Schema(description = "权限标识", example = "system:user:list")
    @Length(max = 100, message = "{validation.menu.permission.maxLength}")
    private String permission;

    /**
     * 路由地址
     */
    @Schema(description = "路由地址", example = "/system/user")
    @Length(max = 255, message = "{validation.menu.route.maxLength}")
    private String path;

    /**
     * 组件名称
     */
    @Schema(description = "组件名称", example = "User")
    @Length(max = 50, message = "{validation.menu.componentName.maxLength}")
    private String name;

    /**
     * 组件路径
     */
    @Schema(description = "组件路径", example = "/system/user/index")
    @Length(max = 255, message = "{validation.menu.componentPath.maxLength}")
    private String component;

    /**
     * 重定向地址
     */
    @Schema(description = "重定向地址")
    private String redirect;

    /**
     * 是否外链
     */
    @Schema(description = "是否外链", example = "false")
    private Boolean isExternal;

    /**
     * 是否缓存
     */
    @Schema(description = "是否缓存", example = "false")
    private Boolean isCache;

    /**
     * 是否隐藏
     */
    @Schema(description = "是否隐藏", example = "false")
    private Boolean isHidden;

    /**
     * 上级菜单 ID
     */
    @Schema(description = "上级菜单 ID", example = "1000")
    private Long parentId;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    @NotNull(message = "{validation.status.invalid}")
    private DisEnableStatusEnum status;

    /**
     * 去除译文首尾空白，保留 null（未提交）与空串（清除）的区别。
     *
     * @param titleEn 英文标题
     * @since 5.0.0
     */
    public void setTitleEn(String titleEn) {
        this.titleEn = titleEn == null ? null : titleEn.strip();
    }
}

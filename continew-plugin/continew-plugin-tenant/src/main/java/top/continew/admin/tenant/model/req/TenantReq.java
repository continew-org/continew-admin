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

package top.continew.admin.tenant.model.req;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.constant.RegexConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.starter.extension.crud.validation.CrudValidationGroup;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 租户创建或修改请求参数
 *
 * @author 小熊
 * @author Charles7c
 * @since 3.4.1
 */
@Data
@Schema(description = "租户创建或修改请求参数")
public class TenantReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 名称
     */
    @Schema(description = "名称", example = "Xxx租户")
    @NotBlank(message = "{validation.name.required}")
    @Length(max = 30, message = "{validation.name.maxLength}")
    private String name;

    /**
     * 域名
     */
    @Schema(description = "域名", example = "https://T0sL6RWv0vFh.continew.top/")
    @Length(max = 255, message = "{validation.domain.maxLength}")
    @Pattern(regexp = RegexConstants.HTTP_HOST, message = "{validation.domain.format}")
    private String domain;

    /**
     * 过期时间
     */
    @Schema(description = "过期时间", example = "2023-08-08 08:08:08", type = "string")
    @Future(message = "{validation.tenant.expires.future}")
    private LocalDateTime expireTime;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "租户描述")
    @Length(max = 200, message = "{validation.description.maxLength}")
    private String description;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 套餐 ID
     */
    @Schema(description = "套餐 ID", example = "1")
    @NotNull(message = "{validation.tenant.package.required}")
    private Long packageId;

    /**
     * 管理员用户名
     */
    @Schema(description = "管理员用户名", example = "zhangsan")
    @NotBlank(message = "{validation.tenant.adminUsername.required}",
        groups = CrudValidationGroup.Create.class)
    @Pattern(regexp = RegexConstants.USERNAME,
        message = "{validation.tenant.adminUsername.pattern}")
    private String adminUsername;

    /**
     * 管理员密码
     */
    @Schema(description = "管理员密码", example = "RSA 公钥加密的管理员密码")
    @NotBlank(message = "{validation.tenant.adminPassword.required}",
        groups = CrudValidationGroup.Create.class)
    private String adminPassword;

    /**
     * 编码
     */
    @JsonIgnore
    @Schema(hidden = true)
    private String code;

    /**
     * ID
     */
    @JsonIgnore
    @Schema(hidden = true)
    private Long id;
}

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

package top.continew.admin.system.model.req.user;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.constant.RegexConstants;
import top.continew.starter.extension.crud.validation.CrudValidationGroup;
import top.continew.starter.validation.constraints.Mobile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;

/**
 * 用户导入行数据请求参数
 *
 * @author Kils
 * @since 3.2.0
 */
@Data
@Schema(description = "用户导入行数据请求参数")
public class UserImportRowReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户名
     */
    @NotBlank(message = "{validation.username.required}")
    @Pattern(regexp = RegexConstants.USERNAME, message = "{validation.username.pattern}")
    private String username;

    /**
     * 昵称
     */
    @NotBlank(message = "{validation.nickname.required}")
    @Pattern(regexp = RegexConstants.GENERAL_NAME, message = "{validation.nickname.pattern}")
    private String nickname;

    /**
     * 密码
     */
    @NotBlank(message = "{validation.password.required}", groups = CrudValidationGroup.Create.class)
    private String password;

    /**
     * 部门名称
     */
    @NotBlank(message = "{validation.user.dept.required}")
    private String deptName;

    /**
     * 角色
     */
    @NotBlank(message = "{validation.user.roles.required}")
    private String roleName;

    /**
     * 性别
     */
    private String gender;

    /**
     * 邮箱
     */
    @Length(max = 255, message = "{validation.email.maxLength}")
    @Email(message = "{validation.email.format}")
    private String email;

    /**
     * 手机号码
     */
    @Mobile
    private String phone;

    /**
     * 描述
     */
    private String description;
}

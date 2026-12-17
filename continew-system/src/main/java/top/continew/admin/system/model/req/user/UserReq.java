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

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AccessLevel;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.constant.RegexConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.starter.extension.crud.validation.CrudValidationGroup;
import top.continew.starter.validation.constraints.Mobile;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 用户创建或修改请求参数
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Data
@Schema(description = "用户创建或修改请求参数")
public class UserReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 用户名
     */
    @Schema(description = "用户名", example = "zhangsan")
    @NotBlank(message = "{validation.username.required}", groups = CrudValidationGroup.Create.class)
    @Pattern(regexp = RegexConstants.USERNAME, message = "{validation.username.pattern}")
    private String username;

    /**
     * 昵称
     */
    @Schema(description = "昵称", example = "张三")
    @NotBlank(message = "{validation.nickname.required}", groups = CrudValidationGroup.Create.class)
    @Pattern(regexp = RegexConstants.GENERAL_NAME, message = "{validation.nickname.pattern}")
    private String nickname;

    /**
     * 密码
     */
    @Schema(description = "密码", example = "RSA 公钥加密的密码")
    @NotBlank(message = "{validation.password.required}", groups = CrudValidationGroup.Create.class)
    private String password;

    /**
     * 邮箱
     */
    @Schema(description = "邮箱", example = "123456789@qq.com")
    @Length(max = 255, message = "{validation.email.maxLength}")
    @Email(message = "{validation.email.format}")
    private String email;

    /**
     * 手机号
     */
    @Schema(description = "手机号", example = "13811111111")
    @Mobile
    private String phone;

    /**
     * 性别
     */
    @Schema(description = "性别", example = "1")
    @NotNull(message = "{validation.user.gender.invalid}",
        groups = CrudValidationGroup.Create.class)
    private GenderEnum gender;

    /**
     * 所属部门
     */
    @Schema(description = "所属部门", example = "5")
    @NotNull(message = "{validation.user.dept.required}", groups = CrudValidationGroup.Create.class)
    private Long deptId;

    /**
     * 所属角色
     */
    @Schema(description = "所属角色", example = "2")
    @NotEmpty(message = "{validation.user.roles.required}",
        groups = CrudValidationGroup.Create.class)
    private List<Long> roleIds;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "张三描述信息")
    @Length(max = 200, message = "{validation.description.maxLength}")
    private String description;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 请求中显式出现的字段名，用于区分未传与显式 null
     */
    @JsonIgnore
    @Getter(AccessLevel.NONE)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private final Set<String> presentFields = new HashSet<>();

    /**
     * 判断请求是否显式传入指定字段
     *
     * @param fieldName 字段名
     * @return true：已传入；false：未传入
     */
    public boolean isFieldPresent(String fieldName) {
        return presentFields.contains(fieldName);
    }

    public void setUsername(String username) {
        this.username = username;
        presentFields.add("username");
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
        presentFields.add("nickname");
    }

    public void setEmail(String email) {
        this.email = email;
        presentFields.add("email");
    }

    public void setPhone(String phone) {
        this.phone = phone;
        presentFields.add("phone");
    }

    public void setGender(GenderEnum gender) {
        this.gender = gender;
        presentFields.add("gender");
    }

    public void setDeptId(Long deptId) {
        this.deptId = deptId;
        presentFields.add("deptId");
    }

    public void setRoleIds(List<Long> roleIds) {
        this.roleIds = roleIds;
        presentFields.add("roleIds");
    }

    public void setDescription(String description) {
        this.description = description;
        presentFields.add("description");
    }

    public void setStatus(DisEnableStatusEnum status) {
        this.status = status;
        presentFields.add("status");
    }
}

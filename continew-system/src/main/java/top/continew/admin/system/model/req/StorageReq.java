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

import cn.sticki.spel.validator.constrain.SpelNotBlank;
import cn.sticki.spel.validator.jakarta.SpelValid;
import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.hibernate.validator.constraints.Length;
import top.continew.admin.common.constant.RegexConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.system.enums.StorageTypeEnum;
import top.continew.admin.system.validation.ValidationGroup;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.io.Serial;
import java.io.Serializable;

/**
 * 存储创建或修改请求参数
 *
 * @author Charles7c
 * @since 2.2.0
 */
@Data
@SpelValid
@Schema(description = "存储创建或修改请求参数")
public class StorageReq implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 名称
     */
    @Schema(description = "名称", example = "S3对象存储")
    @NotBlank(message = "{validation.name.required}")
    @Length(max = 100, message = "{validation.name.maxLength}")
    private String name;

    /**
     * 编码
     */
    @Schema(description = "编码", example = "s3_aliyun")
    @NotBlank(message = "{validation.code.required}")
    @Pattern(regexp = RegexConstants.GENERAL_CODE, message = "{validation.code.pattern}")
    private String code;

    /**
     * 类型
     */
    @Schema(description = "类型", example = "2")
    @NotNull(message = "{validation.type.invalid}")
    private StorageTypeEnum type;

    /**
     * Access Key
     */
    @Schema(description = "Access Key", example = "LBAI4Fp4dXYcZamU5EXTBdTa")
    @Length(max = 255, message = "{validation.storage.accessKey.maxLength}")
    @NotBlank(message = "{validation.storage.accessKey.required}",
        groups = ValidationGroup.Storage.OSS.class)
    private String accessKey;

    /**
     * Secret Key
     */
    @Schema(description = "Secret Key", example = "RSA 公钥加密的 Secret Key")
    private String secretKey;

    /**
     * Endpoint
     */
    @Schema(description = "Endpoint", example = "http://oss-cn-shanghai.aliyuncs.com")
    @Length(max = 255, message = "{validation.storage.endpoint.maxLength}")
    @NotBlank(message = "{validation.storage.endpoint.required}",
        groups = ValidationGroup.Storage.OSS.class)
    @Pattern(regexp = RegexConstants.URL_HTTP, message = "{validation.storage.endpoint.format}",
        groups = ValidationGroup.Storage.OSS.class)
    private String endpoint;

    /**
     * Bucket/存储路径
     */
    @Schema(description = "Bucket/存储路径", example = "continew-admin")
    @Length(max = 255, message = "{validation.storage.bucket.maxLength}",
        groups = ValidationGroup.Storage.OSS.class)
    @Length(max = 255, message = "{validation.storage.path.maxLength}",
        groups = ValidationGroup.Storage.Local.class)
    @NotBlank(message = "{validation.storage.bucket.required}",
        groups = ValidationGroup.Storage.OSS.class)
    @NotBlank(message = "{validation.storage.path.required}",
        groups = ValidationGroup.Storage.Local.class)
    private String bucketName;

    /**
     * 域名/访问路径
     */
    @Schema(description = "域名/访问路径", example = "https://continew-admin.file.continew.top/")
    @Length(max = 255, message = "{validation.domain.maxLength}",
        groups = ValidationGroup.Storage.OSS.class)
    @Length(max = 255, message = "{validation.storage.accessPath.maxLength}",
        groups = ValidationGroup.Storage.Local.class)
    @NotBlank(message = "{validation.storage.accessPath.required}",
        groups = ValidationGroup.Storage.Local.class)
    private String domain;

    /**
     * 分片上传阈值（字节）
     */
    @Schema(description = "分片上传阈值（字节）", example = "10485760")
    @Min(value = 1, message = "{validation.storage.multipartThreshold.positive}")
    private Long multipartUploadThreshold;

    /**
     * 分片上传大小（字节）
     */
    @Schema(description = "分片上传大小（字节）", example = "5242880")
    @Min(value = 1, message = "{validation.storage.partSize.positive}")
    private Long multipartUploadPartSize;

    /**
     * 本地分片临时目录
     */
    @Schema(description = "本地分片临时目录", example = "/tmp/continew-multipart")
    @Length(max = 255, message = "{validation.storage.partDirectory.maxLength}")
    private String multipartTempDir;

    /**
     * 启用回收站
     */
    @Schema(description = "启用回收站", example = "true")
    @NotNull(message = "{validation.storage.recycleEnabled.invalid}")
    private Boolean recycleBinEnabled;

    /**
     * 回收站路径
     */
    @Schema(description = "回收站路径", example = ".RECYCLE.BIN/")
    @SpelNotBlank(condition = "#this.recycleBinEnabled == true",
        message = "{validation.storage.recyclePath.required}")
    private String recycleBinPath;

    /**
     * 排序
     */
    @Schema(description = "排序", example = "1")
    private Integer sort;

    /**
     * 描述
     */
    @Schema(description = "描述", example = "存储描述")
    @Length(max = 200, message = "{validation.description.maxLength}")
    private String description;

    /**
     * 状态
     */
    @Schema(description = "状态", example = "1")
    private DisEnableStatusEnum status;

    /**
     * 是否为默认存储
     */
    @JsonIgnore
    private Boolean isDefault;
}

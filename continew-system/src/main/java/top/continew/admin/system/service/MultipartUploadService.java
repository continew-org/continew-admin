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

package top.continew.admin.system.service;

import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.system.model.entity.FileDO;
import top.continew.admin.system.model.req.MultipartUploadCreateReq;
import top.continew.admin.system.model.resp.file.MultipartUploadCreateResp;
import top.continew.admin.system.model.resp.file.MultipartUploadPartResp;

/**
 * 分片上传业务接口
 *
 * @author KAI
 * @since 4.1.0
 */
public interface MultipartUploadService {

    /**
     * 初始化分片上传会话。
     *
     * @param req 分片上传初始化请求
     * @return 分片上传初始化响应
     */
    MultipartUploadCreateResp initMultipartUpload(MultipartUploadCreateReq req);

    /**
     * 上传单个分片。
     *
     * @param file 分片文件
     * @param uploadId 上传会话 ID
     * @param partNumber 分片序号
     * @param path 对象存储路径
     * @return 分片上传响应
     */
    MultipartUploadPartResp uploadPart(MultipartFile file, String uploadId, Integer partNumber,
        String path);

    /**
     * 完成分片上传并返回文件记录。
     *
     * @param uploadId 上传会话 ID
     * @return 完成的文件实体
     */
    FileDO completeMultipartUpload(String uploadId);

    /**
     * 取消分片上传并清理会话。
     *
     * @param uploadId 上传会话 ID
     */
    void cancelMultipartUpload(String uploadId);
}

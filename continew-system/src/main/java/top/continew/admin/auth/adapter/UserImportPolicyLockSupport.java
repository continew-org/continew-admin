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

package top.continew.admin.auth.adapter;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.system.model.req.user.UserImportRowReq;
import top.continew.starter.cache.redisson.util.RedisUtils;

import java.util.List;

/**
 * 用户导入会话锁目标解析支持
 *
 * @author Charles7c
 * @since 5.0.0
 */
final class UserImportPolicyLockSupport {

    /**
     * 工具类禁止实例化。
     */
    private UserImportPolicyLockSupport() {
    }

    /**
     * 从缓存读取导入行数据与用户名列表，缺失或异常时返回空结果。
     *
     * @param importKey 导入临时缓存键
     * @return 导入行快照
     */
    static ImportRows loadRows(String importKey) {
        if (StrUtil.isBlank(importKey)) {
            return new ImportRows(List.of(), List.of());
        }
        try {
            String data = RedisUtils.get(CacheConstants.DATA_IMPORT_KEY + importKey);
            if (StrUtil.isBlank(data)) {
                return new ImportRows(List.of(), List.of());
            }
            List<UserImportRowReq> rows = JSONUtil.toList(data, UserImportRowReq.class);
            List<String> usernames = rows.stream()
                .map(UserImportRowReq::getUsername)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
            List<String> roleNames = rows.stream()
                .map(UserImportRowReq::getRoleName)
                .filter(StrUtil::isNotBlank)
                .distinct()
                .toList();
            return new ImportRows(usernames, roleNames);
        } catch (RuntimeException e) {
            throw new IllegalStateException("用户导入会话解析失败，无法确定会话策略锁目标", e);
        }
    }

    /**
     * 加载导入批次中的用户名列表。
     *
     * @param importKey 导入临时缓存键
     * @return 用户名列表
     */
    static List<String> loadUsernames(String importKey) {
        return loadRows(importKey).usernames();
    }

    record ImportRows(List<String> usernames, List<String> roleNames) {
    }
}

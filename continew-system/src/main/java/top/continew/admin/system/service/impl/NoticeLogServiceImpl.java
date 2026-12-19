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

package top.continew.admin.system.service.impl;

import cn.hutool.core.collection.CollUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.system.mapper.NoticeLogMapper;
import top.continew.admin.system.model.entity.NoticeLogDO;
import top.continew.admin.system.service.NoticeLogService;
import top.continew.starter.core.util.CollUtils;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * 公告日志业务实现
 *
 * @author Charles7c
 * @since 3.7.0
 */
@Service
@RequiredArgsConstructor
public class NoticeLogServiceImpl implements NoticeLogService {

    private final NoticeLogMapper baseMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean add(List<Long> userIds, Long noticeId) {
        if (CollUtil.isEmpty(userIds) || noticeId == null) {
            return false;
        }
        List<Long> targetUserIds =
            userIds.stream().filter(Objects::nonNull).distinct().toList();
        if (CollUtil.isEmpty(targetUserIds)) {
            return false;
        }
        // 按 (notice_id, user_id) 复合主键定点检查本次读取用户，避免锁内加载公告全部已读用户
        List<Long> existingUserIds = baseMapper.lambdaQuery()
            .select(NoticeLogDO::getUserId)
            .eq(NoticeLogDO::getNoticeId, noticeId)
            .in(NoticeLogDO::getUserId, targetUserIds)
            .list()
            .stream()
            .map(NoticeLogDO::getUserId)
            .toList();
        Collection<Long> addedUserIds = CollUtil.subtract(targetUserIds, existingUserIds);
        if (CollUtil.isEmpty(addedUserIds)) {
            return false;
        }
        // 新增没有关联的
        LocalDateTime now = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        List<NoticeLogDO> noticeLogs =
            CollUtils.mapToList(addedUserIds, userId -> new NoticeLogDO(noticeId, userId, now));
        return baseMapper.insertBatch(noticeLogs);
    }

    @Override
    public void deleteByNoticeIds(List<Long> noticeIds) {
        if (CollUtil.isEmpty(noticeIds)) {
            return;
        }
        baseMapper.lambdaUpdate().in(NoticeLogDO::getNoticeId, noticeIds).remove();
    }

    @Override
    public List<Long> listUserIdByNoticeId(Long noticeId) {
        return baseMapper.lambdaQuery()
            .select(NoticeLogDO::getUserId)
            .eq(NoticeLogDO::getNoticeId, noticeId)
            .list()
            .stream()
            .map(NoticeLogDO::getUserId)
            .toList();
    }
}

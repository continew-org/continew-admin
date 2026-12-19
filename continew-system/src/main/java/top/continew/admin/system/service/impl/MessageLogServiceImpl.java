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
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.system.mapper.MessageLogMapper;
import top.continew.admin.system.model.entity.MessageLogDO;
import top.continew.admin.system.service.MessageLogService;
import top.continew.starter.core.util.CollUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 消息日志业务实现
 *
 * @author Bull-BCLS
 * @author Charles7c
 * @since 1.3.0
 */
@Service
@RequiredArgsConstructor
public class MessageLogServiceImpl implements MessageLogService {

    private static final int BATCH_SIZE = 500;

    private final MessageLogMapper baseMapper;

    @Override
    public void addWithUserId(List<Long> messageIds, Long userId) {
        List<Long> targetIds = normalizeIds(messageIds, userId);
        if (CollUtil.isEmpty(targetIds)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID);
        for (List<Long> batch : partition(targetIds)) {
            Map<Long, MessageLogDO> existingLogs = listLogs(batch, userId).stream()
                .collect(
                    Collectors.toMap(MessageLogDO::getMessageId, Function.identity(), (a, b) -> a));
            List<Long> unreadIds = existingLogs.values()
                .stream()
                .filter(log -> !Boolean.TRUE.equals(log.getIsDeleted())
                    && log.getReadTime() == null)
                .map(MessageLogDO::getMessageId)
                .toList();
            if (CollUtil.isNotEmpty(unreadIds)) {
                baseMapper.lambdaUpdate()
                    .set(MessageLogDO::getReadTime, now)
                    .in(MessageLogDO::getMessageId, unreadIds)
                    .eq(MessageLogDO::getUserId, userId)
                    .eq(MessageLogDO::getIsDeleted, false)
                    .isNull(MessageLogDO::getReadTime)
                    .update();
            }
            List<Long> absentIds = batch.stream()
                .filter(messageId -> !existingLogs.containsKey(messageId))
                .toList();
            if (CollUtil.isNotEmpty(absentIds)) {
                baseMapper.insert(CollUtils.mapToList(absentIds,
                    messageId -> new MessageLogDO(messageId, userId, now, Boolean.FALSE)));
            }
        }
    }

    @Override
    public void deleteByUserId(List<Long> messageIds, Long userId) {
        List<Long> targetIds = normalizeIds(messageIds, userId);
        if (CollUtil.isEmpty(targetIds)) {
            return;
        }
        for (List<Long> batch : partition(targetIds)) {
            List<MessageLogDO> existingLogs = listLogs(batch, userId);
            Map<Long, MessageLogDO> existingMap = existingLogs.stream()
                .collect(
                    Collectors.toMap(MessageLogDO::getMessageId, Function.identity(), (a, b) -> a));
            List<Long> activeIds = existingLogs.stream()
                .filter(log -> !Boolean.TRUE.equals(log.getIsDeleted()))
                .map(MessageLogDO::getMessageId)
                .toList();
            if (CollUtil.isNotEmpty(activeIds)) {
                baseMapper.lambdaUpdate()
                    .set(MessageLogDO::getIsDeleted, true)
                    .in(MessageLogDO::getMessageId, activeIds)
                    .eq(MessageLogDO::getUserId, userId)
                    .eq(MessageLogDO::getIsDeleted, false)
                    .update();
            }
            List<Long> absentIds = batch.stream()
                .filter(messageId -> !existingMap.containsKey(messageId))
                .toList();
            if (CollUtil.isNotEmpty(absentIds)) {
                baseMapper.insert(CollUtils.mapToList(absentIds,
                    messageId -> new MessageLogDO(messageId, userId, null, Boolean.TRUE)));
            }
        }
    }

    private List<Long> normalizeIds(List<Long> messageIds, Long userId) {
        if (CollUtil.isEmpty(messageIds) || userId == null) {
            return List.of();
        }
        return messageIds.stream().filter(Objects::nonNull).distinct().toList();
    }

    private List<MessageLogDO> listLogs(List<Long> messageIds, Long userId) {
        return baseMapper.lambdaQuery()
            .in(MessageLogDO::getMessageId, messageIds)
            .eq(MessageLogDO::getUserId, userId)
            .list();
    }

    private List<List<Long>> partition(List<Long> ids) {
        if (ids.size() <= BATCH_SIZE) {
            return List.of(ids);
        }
        List<List<Long>> batches = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += BATCH_SIZE) {
            batches.add(ids.subList(i, Math.min(i + BATCH_SIZE, ids.size())));
        }
        return batches;
    }
}

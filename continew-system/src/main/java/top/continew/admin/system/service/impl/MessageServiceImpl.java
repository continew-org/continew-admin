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

import cn.crane4j.annotation.AutoOperate;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.enums.MessageTypeEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.model.entity.MessageDO;
import top.continew.admin.system.model.query.MessageQuery;
import top.continew.admin.system.model.req.MessageReq;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.model.resp.message.MessageResp;
import top.continew.admin.system.model.resp.message.MessageTypeUnreadResp;
import top.continew.admin.system.model.resp.message.MessageUnreadResp;
import top.continew.admin.system.service.MessageLogService;
import top.continew.admin.system.service.MessageService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.messaging.websocket.util.WebSocketUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 消息业务实现
 *
 * @author Bull-BCLS
 * @author Charles7c
 * @since 1.3.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MessageServiceImpl implements MessageService {

    private final MessageMapper baseMapper;
    private final MessageLogService messageLogService;
    private final ConcurrentHashMap<Long, UserPushLock> unreadPushLocks =
        new ConcurrentHashMap<>();

    @Override
    @AutoOperate(type = MessageResp.class, on = "list")
    public PageResp<MessageResp> page(MessageQuery query, PageQuery pageQuery) {
        IPage<MessageResp> page =
            baseMapper.selectMessagePage(new Page<>(pageQuery.getPage(), pageQuery
                .getSize()), query);
        return PageResp.build(page);
    }

    @Override
    public MessageDetailResp get(Long id, Long userId) {
        if (id == null || userId == null) {
            return null;
        }
        return baseMapper.selectMessageById(id, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class, isolation = Isolation.READ_COMMITTED)
    public void readMessage(List<Long> ids, Long userId) {
        if (userId == null) {
            return;
        }
        if (ids != null && !ids.isEmpty()) {
            List<Long> targetIds =
                ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
            if (targetIds.isEmpty()) {
                return;
            }
            readUnreadInBatches(userId, targetIds);
        } else {
            readAllInBatches(userId);
        }
        notifyUnreadCountAfterCommit(userId);
    }

    private void readAllInBatches(Long userId) {
        // 用数据库临时表固定本轮初始快照的候选 ID，避免分批间新提交或延迟提交的消息进入本轮
        baseMapper.dropReadCandidateTable();
        baseMapper.createReadCandidateTable();
        Throwable failure = null;
        try {
            baseMapper.insertReadCandidates(userId, currentTenantId());
            List<Long> batch =
                baseMapper.selectReadCandidateIds(null, MessageLogServiceImpl.BATCH_SIZE);
            while (CollUtil.isNotEmpty(batch)) {
                List<Long> unreadIds = baseMapper.selectUnreadIdsByUserIdForUpdate(userId, batch);
                if (CollUtil.isNotEmpty(unreadIds)) {
                    messageLogService.addWithUserId(unreadIds, userId);
                }
                if (batch.size() < MessageLogServiceImpl.BATCH_SIZE) {
                    batch = List.of();
                } else {
                    batch = baseMapper.selectReadCandidateIds(batch.get(batch.size() - 1),
                        MessageLogServiceImpl.BATCH_SIZE);
                }
            }
        } catch (RuntimeException | Error e) {
            failure = e;
        }
        try {
            baseMapper.dropReadCandidateTable();
        } catch (RuntimeException | Error cleanupFailure) {
            if (failure != null) {
                failure.addSuppressed(cleanupFailure);
            } else {
                failure = cleanupFailure;
            }
        }
        if (failure instanceof RuntimeException runtimeException) {
            throw runtimeException;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }

    private Long currentTenantId() {
        return TenantContextHolder.isTenantEnabled() && !TenantContextHolder.isIgnore()
            ? TenantContextHolder.getTenantId() : null;
    }

    private void readUnreadInBatches(Long userId, List<Long> targetIds) {
        for (List<Long> batch : CollUtil.split(targetIds, MessageLogServiceImpl.BATCH_SIZE)) {
            List<Long> unreadIds = baseMapper.selectUnreadIdsByUserIdForUpdate(userId, batch);
            if (CollUtil.isNotEmpty(unreadIds)) {
                messageLogService.addWithUserId(unreadIds, userId);
            }
        }
    }

    @Override
    public MessageUnreadResp countUnreadByUserId(Long userId, Boolean isDetail) {
        MessageUnreadResp unreadResp = new MessageUnreadResp();
        Long total = 0L;
        if (Boolean.TRUE.equals(isDetail)) {
            List<MessageTypeUnreadResp> unreadCounts = new ArrayList<>();
            for (MessageTypeEnum messageType : MessageTypeEnum.values()) {
                MessageTypeUnreadResp typeResp = new MessageTypeUnreadResp();
                typeResp.setType(messageType);
                Long count =
                    baseMapper.selectUnreadCountByUserIdAndType(userId, messageType.getValue());
                typeResp.setCount(count);
                unreadCounts.add(typeResp);
                total += count;
            }
            unreadResp.setDetails(unreadCounts);
        } else {
            total = baseMapper.selectUnreadCountByUserIdAndType(userId, null);
        }
        unreadResp.setTotal(total);
        return unreadResp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void add(MessageReq req, List<String> userIds) {
        MessageDO message = BeanUtil.copyProperties(req, MessageDO.class);
        message.setScope(CollUtil.isEmpty(userIds) ? NoticeScopeEnum.ALL : NoticeScopeEnum.USER);
        message.setUsers(userIds);
        baseMapper.insert(message);
        // 发送消息给指定在线用户
        if (CollUtil.isNotEmpty(userIds)) {
            // 顺序执行：本方法处于 @Transactional 之下，且是阻塞式的 Redis 与 WebSocket 调用，
            // 放到 ForkJoinPool 公共池上既拿不到事务与租户上下文，也会阻塞公共池
            userIds.forEach(userId -> {
                List<String> tokens = StpUtil.getTokenValueListByLoginId(userId);
                tokens.forEach(token -> WebSocketUtils.sendMessageToAll(token, "1"));
            });
            return;
        }
        // 发送消息给所有在线用户
        WebSocketUtils.sendMessage("1");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(List<Long> ids, Long userId) {
        if (ids == null || ids.isEmpty() || userId == null) {
            return;
        }
        List<Long> targetIds = ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
        if (targetIds.isEmpty()) {
            return;
        }
        // 仅标记当前用户有权接收的消息，不删除共享消息本体与其他收件人的记录
        List<Long> ownIds = new ArrayList<>();
        for (List<Long> batch : CollUtil.split(targetIds, MessageLogServiceImpl.BATCH_SIZE)) {
            ownIds.addAll(baseMapper.selectRecipientMessageIdsByIdsForUpdate(userId, batch));
        }
        if (CollUtil.isEmpty(ownIds)) {
            return;
        }
        for (List<Long> batch : CollUtil.split(ownIds, MessageLogServiceImpl.BATCH_SIZE)) {
            messageLogService.deleteByUserId(batch, userId);
        }
        notifyUnreadCountAfterCommit(userId);
    }

    private void notifyUnreadCountAfterCommit(Long userId) {
        TransactionUtils.afterCommit(() -> {
            UserPushLock pushLock = acquirePushLock(userId);
            try {
                synchronized (pushLock) {
                    String unreadCount = String.valueOf(
                        baseMapper.selectUnreadCountByUserIdAndType(userId, null));
                    List<String> tokens = StpUtil.getTokenValueListByLoginId(userId);
                    if (CollUtil.isEmpty(tokens)) {
                        return;
                    }
                    // 遍历该用户全部在线令牌推送未读数：多会话并发时仅取最新令牌会遗漏其余会话；
                    // sendMessageToAll 覆盖同一令牌下多标签页的全部连接
                    tokens.forEach(token -> sendUnreadCountQuietly(userId, token, unreadCount));
                }
            } catch (Exception e) {
                log.warn("刷新消息未读数失败，用户 ID：{}，原因：{}", userId, e.getMessage());
            } finally {
                releasePushLock(userId, pushLock);
            }
        });
    }

    private UserPushLock acquirePushLock(Long userId) {
        return unreadPushLocks.compute(userId, (key, existing) -> {
            UserPushLock lock = existing == null ? new UserPushLock() : existing;
            lock.references++;
            return lock;
        });
    }

    private void releasePushLock(Long userId, UserPushLock lock) {
        unreadPushLocks.computeIfPresent(userId, (key, existing) -> {
            if (existing != lock) {
                return existing;
            }
            existing.references--;
            return existing.references == 0 ? null : existing;
        });
    }

    private void sendUnreadCountQuietly(Long userId, String token, String unreadCount) {
        try {
            WebSocketUtils.sendMessageToAll(token, unreadCount);
        } catch (Exception e) {
            log.warn("推送消息未读数失败，用户 ID：{}，原因：{}", userId, e.getMessage());
        }
    }

    private static final class UserPushLock {

        private int references;
    }
}

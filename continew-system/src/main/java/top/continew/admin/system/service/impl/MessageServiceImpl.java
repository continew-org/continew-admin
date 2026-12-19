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
import top.continew.starter.messaging.websocket.util.WebSocketUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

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

    private static final int UNREAD_PUSH_LOCK_COUNT = 64;

    private final MessageMapper baseMapper;
    private final MessageLogService messageLogService;
    private final Object[] unreadPushLocks = createPushLocks();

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
    @Transactional(rollbackFor = Exception.class)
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
            for (List<Long> batch : CollUtil.split(targetIds, MessageLogServiceImpl.BATCH_SIZE)) {
                List<Long> unreadIds =
                    baseMapper.selectUnreadIdsByUserIdForUpdate(userId, batch, null, null);
                if (CollUtil.isNotEmpty(unreadIds)) {
                    messageLogService.addWithUserId(unreadIds, userId);
                }
            }
        } else {
            // 与个人删除共用消息行锁，按 ID 游标分批锁定未读消息，避免一次加载全部 ID
            long lastId = 0L;
            while (true) {
                List<Long> unreadIds = baseMapper.selectUnreadIdsByUserIdForUpdate(userId, null,
                    lastId, MessageLogServiceImpl.BATCH_SIZE);
                if (CollUtil.isEmpty(unreadIds)) {
                    break;
                }
                messageLogService.addWithUserId(unreadIds, userId);
                lastId = unreadIds.get(unreadIds.size() - 1);
                if (unreadIds.size() < MessageLogServiceImpl.BATCH_SIZE) {
                    break;
                }
            }
        }
        notifyUnreadCountAfterCommit(userId);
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
            try {
                Object lock = unreadPushLocks[(int) Math.floorMod(userId,
                    (long) unreadPushLocks.length)];
                synchronized (lock) {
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
            }
        });
    }

    private void sendUnreadCountQuietly(Long userId, String token, String unreadCount) {
        try {
            WebSocketUtils.sendMessageToAll(token, unreadCount);
        } catch (Exception e) {
            log.warn("推送消息未读数失败，用户 ID：{}，原因：{}", userId, e.getMessage());
        }
    }

    private static Object[] createPushLocks() {
        Object[] locks = new Object[UNREAD_PUSH_LOCK_COUNT];
        for (int i = 0; i < locks.length; i++) {
            locks[i] = new Object();
        }
        return locks;
    }
}

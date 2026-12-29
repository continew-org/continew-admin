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
import cn.hutool.core.util.StrUtil;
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
import top.continew.starter.extension.tenant.util.TenantUtils;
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
    private final ConcurrentHashMap<Object, UserPushLock> unreadPushLocks =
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

    /**
     * 借助临时表固定候选消息并分批将用户全部消息标记为已读。
     *
     * @param userId 用户 ID
     */
    private void readAllInBatches(Long userId) {
        // 用数据库临时表固定本轮初始快照的候选 ID，避免分批间新提交或延迟提交的消息进入本轮
        try (ReadCandidateTableScope ignored = new ReadCandidateTableScope(baseMapper)) {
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
        }
    }

    /**
     * 获取当前生效的租户 ID，未启用或忽略租户时返回 null。
     *
     * @return 当前租户 ID，未启用时为 null
     */
    private Long currentTenantId() {
        return TenantContextHolder.isTenantEnabled() && !TenantContextHolder.isIgnore()
            ? TenantContextHolder.getTenantId() : null;
    }

    /**
     * 分批锁定并标记目标消息为已读。
     *
     * @param userId 用户 ID
     * @param targetIds 目标消息 ID 列表
     */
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
        List<String> recipients = normalizeRecipients(userIds);
        MessageDO message = BeanUtil.copyProperties(req, MessageDO.class);
        message.setScope(CollUtil.isEmpty(recipients) ? NoticeScopeEnum.ALL : NoticeScopeEnum.USER);
        message.setUsers(recipients);
        baseMapper.insert(message);
        Long tenantId = currentTenantId();
        TransactionUtils.afterCommit(() -> pushMessage(tenantId, recipients));
    }

    /**
     * 规范化消息接收人 ID 并去重。
     *
     * @param userIds 用户 ID 集合
     * @return 规范化后的接收人列表
     */
    private List<String> normalizeRecipients(List<String> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return List.of();
        }
        return userIds.stream()
            .filter(Objects::nonNull)
            .map(StrUtil::trim)
            .filter(StrUtil::isNotBlank)
            .map(this::canonicalRecipient)
            .distinct()
            .toList();
    }

    /**
     * 将可解析为数字的接收人 ID 统一为规范数字字符串。
     *
     * @param userId 用户 ID
     * @return 规范化接收人
     */
    private String canonicalRecipient(String userId) {
        Long parsed = parseRecipientId(userId);
        return parsed == null ? userId : parsed.toString();
    }

    /**
     * 将接收人字符串解析为正整数 ID，非法值返回 null。
     *
     * @param userId 用户 ID
     * @return 正整数 ID，非法时为 null
     */
    private static Long parseRecipientId(String userId) {
        try {
            long parsed = Long.parseLong(userId);
            return parsed > 0 ? parsed : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * 在指定租户上下文内向接收人或全员推送新消息提醒。
     *
     * @param tenantId 租户 ID
     * @param recipients 消息接收人列表
     */
    private void pushMessage(Long tenantId, List<String> recipients) {
        Runnable push = () -> {
            if (CollUtil.isNotEmpty(recipients)) {
                recipients.forEach(this::pushMessageToUser);
                return;
            }
            pushMessageToAll();
        };
        try {
            if (tenantId != null) {
                TenantUtils.execute(tenantId, push);
            } else {
                push.run();
            }
        } catch (Exception e) {
            log.warn("推送新消息提醒失败，接收人数：{}，原因：{}", recipients.size(), e.getMessage());
        }
    }

    /**
     * 向指定用户的全部在线令牌推送新消息提醒。
     *
     * @param userId 用户 ID
     */
    private void pushMessageToUser(String userId) {
        Object lockKey = pushLockKey(userId);
        UserPushLock pushLock = acquirePushLock(lockKey);
        try {
            synchronized (pushLock) {
                List<String> tokens = StpUtil.getTokenValueListByLoginId(userId);
                if (CollUtil.isEmpty(tokens)) {
                    return;
                }
                tokens.forEach(token -> WebSocketUtils.sendMessageToAll(token, "1"));
            }
        } catch (Exception e) {
            log.warn("推送新消息提醒失败，用户 ID：{}，原因：{}", userId, e.getMessage());
        } finally {
            releasePushLock(lockKey, pushLock);
        }
    }

    /**
     * 向全部在线用户推送新消息提醒。
     */
    private void pushMessageToAll() {
        try {
            WebSocketUtils.sendMessage("1");
        } catch (Exception e) {
            log.warn("推送新消息提醒失败，原因：{}", e.getMessage());
        }
    }

    /**
     * 将接收人标识转换为推送锁键。
     *
     * @param userId 用户 ID
     * @return 推送锁键
     */
    private Object pushLockKey(String userId) {
        Long parsed = parseRecipientId(userId);
        return parsed == null ? userId : parsed;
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

    /**
     * 在事务提交后推送用户最新未读消息数。
     *
     * @param userId 用户 ID
     */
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

    /**
     * 获取或复用用户推送锁并增加引用计数。
     *
     * @param key 推送锁键
     * @return 用户推送锁
     */
    private UserPushLock acquirePushLock(Object key) {
        return unreadPushLocks.compute(key, (k, existing) -> {
            UserPushLock lock = existing == null ? new UserPushLock() : existing;
            lock.references++;
            return lock;
        });
    }

    /**
     * 释放用户推送锁引用，计数归零时移除。
     *
     * @param key 推送锁键
     * @param lock 用户推送锁对象
     */
    private void releasePushLock(Object key, UserPushLock lock) {
        unreadPushLocks.computeIfPresent(key, (k, existing) -> {
            if (existing != lock) {
                return existing;
            }
            existing.references--;
            return existing.references == 0 ? null : existing;
        });
    }

    /**
     * 静默推送未读数，发送异常仅记录告警。
     *
     * @param userId 用户 ID
     * @param token 访问令牌
     * @param unreadCount 未读数字符串
     */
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

    private static final class ReadCandidateTableScope implements AutoCloseable {

        private final MessageMapper baseMapper;

        /**
         * 创建已读候选临时表作用域，初始化时重建临时表。
         *
         * @param baseMapper 基础 Mapper
         */
        private ReadCandidateTableScope(MessageMapper baseMapper) {
            this.baseMapper = baseMapper;
            baseMapper.dropReadCandidateTable();
            baseMapper.createReadCandidateTable();
        }

        @Override
        public void close() {
            baseMapper.dropReadCandidateTable();
        }
    }
}

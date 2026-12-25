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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.system.enums.MessageTypeEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.model.entity.MessageDO;
import top.continew.admin.system.model.req.MessageReq;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.model.resp.message.MessageUnreadResp;
import top.continew.admin.system.service.MessageLogService;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;
import top.continew.starter.messaging.websocket.util.WebSocketUtils;

import java.lang.management.ManagementFactory;
import java.lang.management.MonitorInfo;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.IntStream;

/**
 * 消息业务单元测试。
 *
 * <p>覆盖未读数统计（总数与分类型明细）、消息创建的范围判定与推送、
 * 接收人范围内的已读与个人删除。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MessageServiceImplTest {

    private MessageMapper messageMapper;
    private MessageLogService messageLogService;
    private MessageServiceImpl messageService;
    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<TenantContextHolder> tenantContextHolderMock;
    private MockedStatic<StpUtil> stpUtilMock;
    private MockedStatic<WebSocketUtils> webSocketUtilsMock;

    @BeforeEach
    void setUp() {
        // 初始化 MessageDO 的 MyBatis-Plus Lambda 列缓存，避免构造 LambdaQueryWrapper 时找不到实体元数据
        MapperBuilderAssistant assistant =
            new MapperBuilderAssistant(new MybatisConfiguration(), MessageDO.class.getName());
        TableInfoHelper.initTableInfo(assistant, MessageDO.class);
        messageMapper = mock(MessageMapper.class);
        messageLogService = mock(MessageLogService.class);
        messageService = new MessageServiceImpl(messageMapper, messageLogService);
        // StpUtil 与 WebSocketUtils 的静态初始化经 SpringUtil 取容器 Bean，先桩 SpringUtil 再模拟二者
        springUtilMock = mockStatic(SpringUtil.class);
        tenantContextHolderMock = mockStatic(TenantContextHolder.class);
        tenantContextHolderMock.when(TenantContextHolder::isTenantEnabled).thenReturn(false);
        stpUtilMock = mockStatic(StpUtil.class);
        webSocketUtilsMock = mockStatic(WebSocketUtils.class);
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
        webSocketUtilsMock.close();
        stpUtilMock.close();
        tenantContextHolderMock.close();
        springUtilMock.close();
    }

    @Test
    void shouldGetMessageByIdWithinRecipient() {
        MessageDetailResp detail = new MessageDetailResp();
        when(messageMapper.selectMessageById(9L, 1L)).thenReturn(detail);

        assertEquals(detail, messageService.get(9L, 1L));
    }

    @Test
    void shouldReturnNullWhenGetWithoutTargetOrUser() {
        assertNull(messageService.get(null, 1L));
        assertNull(messageService.get(9L, null));
        verifyNoInteractions(messageMapper);
    }

    @Test
    void shouldCountUnreadTotalWithoutDetail() {
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(7L);

        MessageUnreadResp resp = messageService.countUnreadByUserId(1L, false);

        assertEquals(7L, resp.getTotal());
        // 非明细模式不逐类型查询
        verify(messageMapper).selectUnreadCountByUserIdAndType(1L, null);
        verify(messageMapper, never()).selectUnreadCountByUserIdAndType(1L, 1);
    }

    @Test
    void shouldCountUnreadDetailPerType() {
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, 1)).thenReturn(2L);
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, 2)).thenReturn(3L);

        MessageUnreadResp resp = messageService.countUnreadByUserId(1L, true);

        assertEquals(5L, resp.getTotal());
        assertEquals(2, resp.getDetails().size());
    }

    @Test
    void shouldReadAllUnreadWhenIdsEmpty() {
        stubReadAllCandidates(List.of(5L));
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(5L)))
            .thenReturn(List.of(5L));
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(List.of(), 1L);

        verify(messageLogService).addWithUserId(List.of(5L), 1L);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"));
    }

    @Test
    void shouldReadAllIncludeNonPositiveCandidateIdAndUseNullFirstCursor() {
        List<Long> candidates = List.of(-2L, -1L);
        stubReadAllCandidates(candidates);
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, candidates))
            .thenReturn(candidates);
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(List.of(), 1L);

        verify(messageMapper).selectReadCandidateIds(isNull(), eq(500));
        verify(messageLogService).addWithUserId(candidates, 1L);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"));
    }

    @Test
    void shouldInsertReadCandidatesWithCurrentNonDefaultTenant() {
        tenantContextHolderMock.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
        tenantContextHolderMock.when(TenantContextHolder::isIgnore).thenReturn(false);
        tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(7L);
        stubReadAllCandidates(List.of());
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of());

        messageService.readMessage(List.of(), 1L);

        verify(messageMapper).insertReadCandidates(1L, 7L);
        verify(messageMapper, times(2)).dropReadCandidateTable();
    }

    @Test
    void shouldPreservePrimaryFailureWhenCandidateCleanupAlsoFails() {
        RuntimeException primary = new IllegalStateException("candidate query failed");
        RuntimeException cleanup = new IllegalStateException("drop failed");
        when(messageMapper.selectReadCandidateIds(any(), any())).thenThrow(primary);
        doNothing().doThrow(cleanup).when(messageMapper).dropReadCandidateTable();

        RuntimeException thrown = assertThrows(RuntimeException.class,
            () -> messageService.readMessage(List.of(), 1L));

        assertSame(primary, thrown);
        assertEquals(1, thrown.getSuppressed().length);
        assertSame(cleanup, thrown.getSuppressed()[0]);
    }

    @Test
    void shouldPreservePrimaryErrorWhenCandidateCleanupAlsoFails() {
        Error primary = new AssertionError("candidate query crashed");
        RuntimeException cleanup = new IllegalStateException("drop failed");
        when(messageMapper.selectReadCandidateIds(any(), any())).thenThrow(primary);
        doNothing().doThrow(cleanup).when(messageMapper).dropReadCandidateTable();

        Error thrown = assertThrows(Error.class,
            () -> messageService.readMessage(List.of(), 1L));

        assertSame(primary, thrown);
        assertEquals(1, thrown.getSuppressed().length);
        assertSame(cleanup, thrown.getSuppressed()[0]);
    }

    @Test
    void shouldPreservePrimaryRuntimeFailureWhenCleanupThrowsError() {
        RuntimeException primary = new IllegalStateException("candidate query failed");
        Error cleanup = new AssertionError("drop crashed");
        when(messageMapper.selectReadCandidateIds(any(), any())).thenThrow(primary);
        doNothing().doThrow(cleanup).when(messageMapper).dropReadCandidateTable();

        RuntimeException thrown = assertThrows(RuntimeException.class,
            () -> messageService.readMessage(List.of(), 1L));

        assertSame(primary, thrown);
        assertEquals(1, thrown.getSuppressed().length);
        assertSame(cleanup, thrown.getSuppressed()[0]);
    }

    @Test
    void shouldPropagateCleanupErrorWhenBusinessSucceeds() {
        Error cleanup = new AssertionError("drop crashed");
        stubReadAllCandidates(List.of());
        doNothing().doThrow(cleanup).when(messageMapper).dropReadCandidateTable();

        Error thrown = assertThrows(Error.class,
            () -> messageService.readMessage(List.of(), 1L));

        assertSame(cleanup, thrown);
    }

    @Test
    void shouldReadOnlyRequestedUnreadMessagesWithinRecipient() {
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(6L, 7L)))
            .thenReturn(List.of(6L));
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(2L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(List.of(7L, 6L, 6L), 1L);

        verify(messageMapper).selectUnreadIdsByUserIdForUpdate(1L, List.of(6L, 7L));
        verify(messageLogService).addWithUserId(List.of(6L), 1L);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "2"));
    }

    @Test
    void shouldReadAllBatchesCandidatesFromTemporaryTable() {
        List<Long> candidates = IntStream.rangeClosed(1, 501).mapToObj(i -> i * 2L).toList();
        List<Long> firstBatch = candidates.subList(0, 500);
        List<Long> tailBatch = candidates.subList(500, 501);
        stubReadAllCandidates(candidates);
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, firstBatch))
            .thenReturn(firstBatch);
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, tailBatch)).thenReturn(tailBatch);
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(null, 1L);

        verify(messageMapper, times(1)).createReadCandidateTable();
        verify(messageMapper, times(1)).insertReadCandidates(1L, null);
        verify(messageMapper, times(2)).dropReadCandidateTable();
        verify(messageMapper).selectUnreadIdsByUserIdForUpdate(1L, firstBatch);
        verify(messageMapper).selectUnreadIdsByUserIdForUpdate(1L, tailBatch);
        verify(messageLogService).addWithUserId(firstBatch, 1L);
        verify(messageLogService).addWithUserId(tailBatch, 1L);
        verify(messageMapper, times(1)).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"), times(1));
    }

    @Test
    void shouldReadAllSingleBatchWhenSnapshotHasExactlyFiveHundred() {
        List<Long> candidates = IntStream.rangeClosed(1, 500).mapToObj(i -> i * 2L).toList();
        stubReadAllCandidates(candidates);
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, candidates))
            .thenReturn(candidates);
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(List.of(), 1L);

        verify(messageMapper, times(1)).selectUnreadIdsByUserIdForUpdate(1L, candidates);
        verify(messageLogService).addWithUserId(candidates, 1L);
        verify(messageMapper, times(1)).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"), times(1));
    }

    @Test
    void shouldContinueReadAllWhenFirstCandidateBatchNoLongerUnread() {
        List<Long> candidates = IntStream.rangeClosed(1, 501).mapToObj(i -> i * 2L).toList();
        List<Long> firstBatch = candidates.subList(0, 500);
        List<Long> tailBatch = candidates.subList(500, 501);
        stubReadAllCandidates(candidates);
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, firstBatch))
            .thenReturn(List.of());
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, tailBatch)).thenReturn(tailBatch);
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));

        messageService.readMessage(List.of(), 1L);

        verify(messageMapper).selectUnreadIdsByUserIdForUpdate(1L, firstBatch);
        verify(messageMapper).selectUnreadIdsByUserIdForUpdate(1L, tailBatch);
        verify(messageLogService, never()).addWithUserId(firstBatch, 1L);
        verify(messageLogService).addWithUserId(tailBatch, 1L);
        verify(messageMapper, times(1)).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"), times(1));
    }

    @Test
    void shouldPushUnreadCountAfterTransactionCommit() {
        stubReadAllCandidates(List.of(5L));
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(5L)))
            .thenReturn(List.of(5L));
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(4L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L)).thenReturn(List.of("t1"));
        TransactionSynchronizationManager.initSynchronization();

        messageService.readMessage(List.of(), 1L);

        verify(messageMapper, never()).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "4"), never());
        List<TransactionSynchronization> synchronizations =
            TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "4"));
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldNotPushUnreadCountWhenTransactionRollsBack() {
        stubReadAllCandidates(List.of(5L));
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(5L)))
            .thenReturn(List.of(5L));
        TransactionSynchronizationManager.initSynchronization();

        messageService.readMessage(List.of(), 1L);
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        TransactionSynchronizationManager.clearSynchronization();

        verify(messageMapper, never()).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verifyNoInteractions();
    }

    @Test
    void shouldIsolateNotificationFailuresAfterCommit() {
        stubReadAllCandidates(List.of(5L));
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(5L)))
            .thenReturn(List.of(5L));
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(1L))
            .thenReturn(List.of("t1", "t2"));
        webSocketUtilsMock.when(() -> WebSocketUtils.sendMessageToAll("t1", "0"))
            .thenThrow(new IllegalStateException("push failed"));
        TransactionSynchronizationManager.initSynchronization();

        assertDoesNotThrow(() -> messageService.readMessage(List.of(), 1L));
        verify(messageMapper, never()).selectUnreadCountByUserIdAndType(1L, null);
        List<TransactionSynchronization> synchronizations =
            TransactionSynchronizationManager.getSynchronizations();

        assertDoesNotThrow(() -> synchronizations.forEach(TransactionSynchronization::afterCommit));

        verify(messageLogService).addWithUserId(List.of(5L), 1L);
        verify(messageMapper).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "0"));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t2", "0"));
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldNotPropagateUnreadCountQueryFailureAfterCommit() {
        stubReadAllCandidates(List.of(5L));
        when(messageMapper.selectUnreadIdsByUserIdForUpdate(1L, List.of(5L)))
            .thenReturn(List.of(5L));
        when(messageMapper.selectUnreadCountByUserIdAndType(1L, null))
            .thenThrow(new IllegalStateException("count failed"));
        TransactionSynchronizationManager.initSynchronization();

        assertDoesNotThrow(() -> messageService.readMessage(List.of(), 1L));
        verify(messageMapper, never()).selectUnreadCountByUserIdAndType(1L, null);
        List<TransactionSynchronization> synchronizations =
            TransactionSynchronizationManager.getSynchronizations();

        assertDoesNotThrow(() -> synchronizations.forEach(TransactionSynchronization::afterCommit));

        verify(messageLogService).addWithUserId(List.of(5L), 1L);
        verify(messageMapper).selectUnreadCountByUserIdAndType(1L, null);
        webSocketUtilsMock.verifyNoInteractions();
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldSerializeSameUserPushAndIsolateDifferentUsers() throws Exception {
        when(messageMapper.selectReadCandidateIds(any(), any())).thenReturn(List.of());
        AtomicInteger user1CountCalls = new AtomicInteger();
        CountDownLatch firstQueryStarted = new CountDownLatch(1);
        CountDownLatch releaseFirstQuery = new CountDownLatch(1);
        when(messageMapper.selectUnreadCountByUserIdAndType(eq(1L), isNull())).thenAnswer(inv -> {
            if (user1CountCalls.incrementAndGet() == 1) {
                firstQueryStarted.countDown();
                if (!releaseFirstQuery.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("等待释放首个未读数查询超时");
                }
            }
            return 0L;
        });
        when(messageMapper.selectUnreadCountByUserIdAndType(eq(65L), isNull())).thenReturn(0L);
        TransactionSynchronizationManager.initSynchronization();
        messageService.readMessage(List.of(), 1L);
        messageService.readMessage(List.of(), 1L);
        messageService.readMessage(List.of(), 65L);
        List<TransactionSynchronization> callbacks =
            TransactionSynchronizationManager.getSynchronizations();
        assertEquals(3, callbacks.size());
        AtomicInteger totalPushes = new AtomicInteger();
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch secondReady = new CountDownLatch(1);
        Thread first = new Thread(
            () -> runCallbackWithLocalMocks(callbacks.get(0), totalPushes, failure, null));
        Thread second = new Thread(
            () -> runCallbackWithLocalMocks(callbacks.get(1), totalPushes, failure, secondReady));
        Thread other = new Thread(
            () -> runCallbackWithLocalMocks(callbacks.get(2), totalPushes, failure, null));
        try {
            first.start();
            assertTrue(firstQueryStarted.await(5, TimeUnit.SECONDS));
            Object user1Lock = unreadPushLocks().get(1L);
            assertNotNull(user1Lock);
            second.start();
            assertTrue(secondReady.await(5, TimeUnit.SECONDS));
            awaitThreadWaitingOnMonitor(first, second, user1Lock);
            verify(messageMapper, times(1)).selectUnreadCountByUserIdAndType(1L, null);
            assertEquals(0, totalPushes.get());
            other.start();
            other.join(5000);
            assertFalse(other.isAlive());
            verify(messageMapper, times(1)).selectUnreadCountByUserIdAndType(65L, null);
            assertEquals(1, totalPushes.get());
            assertEquals(1, unreadPushLocks().size());
            releaseFirstQuery.countDown();
            first.join(5000);
            second.join(5000);
            assertFalse(first.isAlive());
            assertFalse(second.isAlive());
            assertNull(failure.get());
            verify(messageMapper, times(2)).selectUnreadCountByUserIdAndType(1L, null);
            assertEquals(3, totalPushes.get());
            assertTrue(unreadPushLocks().isEmpty());
        } finally {
            releaseFirstQuery.countDown();
            joinQuietly(first);
            joinQuietly(second);
            joinQuietly(other);
        }
    }

    @Test
    void shouldSkipReadWhenOnlyNullIdsProvided() {
        messageService.readMessage(Collections.singletonList(null), 1L);

        verifyNoInteractions(messageMapper, messageLogService);
    }

    @Test
    void shouldSaveUserScopedMessageAndNotifyRecipients() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("标题");
        req.setContent("内容");
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("u1"))
            .thenReturn(List.of("t1", "t2"));

        messageService.add(req, List.of("u1"));

        ArgumentCaptor<MessageDO> captor = ArgumentCaptor.forClass(MessageDO.class);
        verify(messageMapper).insert(captor.capture());
        assertEquals(NoticeScopeEnum.USER, captor.getValue().getScope());
        assertEquals(List.of("u1"), captor.getValue().getUsers());
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "1"));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t2", "1"));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessage("1"), never());
    }

    @Test
    void shouldBroadcastToAllWhenNoRecipients() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("全员公告");
        req.setContent("内容");

        messageService.add(req, List.of());

        ArgumentCaptor<MessageDO> captor = ArgumentCaptor.forClass(MessageDO.class);
        verify(messageMapper).insert(captor.capture());
        assertEquals(NoticeScopeEnum.ALL, captor.getValue().getScope());
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessage("1"));
    }

    @Test
    void shouldCanonicalizeDeduplicateAndPushRecipientsOnce() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("通知");
        req.setContent("内容");
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("1")).thenReturn(List.of("t1"));
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("2")).thenReturn(List.of("t2"));

        messageService.add(req, List.of(" 1 ", "01", "+1", "2", " 2 "));

        ArgumentCaptor<MessageDO> captor = ArgumentCaptor.forClass(MessageDO.class);
        verify(messageMapper).insert(captor.capture());
        assertEquals(List.of("1", "2"), captor.getValue().getUsers());
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "1"), times(1));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t2", "1"), times(1));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessage("1"), never());
    }

    @Test
    void shouldDeferMessagePushUntilTransactionCommit() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("通知");
        req.setContent("内容");
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("1")).thenReturn(List.of("t1"));
        TransactionSynchronizationManager.initSynchronization();

        messageService.add(req, List.of("1"));

        webSocketUtilsMock.verifyNoInteractions();
        stpUtilMock.verifyNoInteractions();
        List<TransactionSynchronization> synchronizations =
            TransactionSynchronizationManager.getSynchronizations();
        synchronizations.forEach(TransactionSynchronization::afterCommit);
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "1"), times(1));
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldNotPushMessageWhenTransactionRollsBack() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("通知");
        req.setContent("内容");
        TransactionSynchronizationManager.initSynchronization();

        messageService.add(req, List.of("1"));
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
        TransactionSynchronizationManager.clearSynchronization();

        webSocketUtilsMock.verifyNoInteractions();
        stpUtilMock.verifyNoInteractions();
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldPushMessageWithinCapturedTenantContextAfterCommit() {
        tenantContextHolderMock.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
        tenantContextHolderMock.when(TenantContextHolder::isIgnore).thenReturn(false);
        tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(7L);
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("通知");
        req.setContent("内容");
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("1")).thenReturn(List.of("t1"));
        TransactionSynchronizationManager.initSynchronization();

        try (MockedStatic<TenantUtils> tenantUtils = mockStatic(TenantUtils.class)) {
            tenantUtils.when(() -> TenantUtils.execute(eq(7L), any(Runnable.class)))
                .thenAnswer(inv -> {
                    ((Runnable) inv.getArgument(1)).run();
                    return null;
                });

            messageService.add(req, List.of("1"));
            tenantUtils.verifyNoInteractions();
            webSocketUtilsMock.verifyNoInteractions();
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);

            tenantUtils.verify(() -> TenantUtils.execute(eq(7L), any(Runnable.class)));
            webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "1"),
                times(1));
        }
    }

    @Test
    void shouldIsolateMessagePushFailureAfterCommit() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("通知");
        req.setContent("内容");
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId("1")).thenReturn(List.of("t1"));
        webSocketUtilsMock.when(() -> WebSocketUtils.sendMessageToAll("t1", "1"))
            .thenThrow(new IllegalStateException("push failed"));
        TransactionSynchronizationManager.initSynchronization();

        messageService.add(req, List.of("1"));

        assertDoesNotThrow(() -> TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit));
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("t1", "1"), times(1));
        assertTrue(unreadPushLocks().isEmpty());
    }

    @Test
    void shouldMarkOwnMessagesDeletedWithoutDeletingSharedMessage() {
        when(messageMapper.selectRecipientMessageIdsByIdsForUpdate(7L, List.of(1L, 2L, 3L)))
            .thenReturn(List.of(1L, 3L));
        when(messageMapper.selectUnreadCountByUserIdAndType(7L, null)).thenReturn(0L);
        stpUtilMock.when(() -> StpUtil.getTokenValueListByLoginId(7L)).thenReturn(List.of("d1"));

        messageService.delete(List.of(3L, 1L, 2L, 1L), 7L);

        verify(messageMapper).selectRecipientMessageIdsByIdsForUpdate(7L, List.of(1L, 2L, 3L));
        verify(messageLogService).deleteByUserId(List.of(1L, 3L), 7L);
        verify(messageMapper, never()).deleteByIds(anyList());
        verify(messageMapper, never()).deleteById(any());
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessageToAll("d1", "0"));
    }

    @Test
    void shouldSkipDeleteWhenNoOwnMessages() {
        when(messageMapper.selectRecipientMessageIdsByIdsForUpdate(7L, List.of(2L)))
            .thenReturn(List.of());

        messageService.delete(List.of(2L), 7L);

        verifyNoInteractions(messageLogService);
        verify(messageMapper, never()).deleteByIds(anyList());
    }

    @Test
    void shouldSkipDeleteWhenIdsEmpty() {
        messageService.delete(List.of(), 7L);

        verifyNoInteractions(messageMapper, messageLogService);
    }

    @Test
    void shouldSkipDeleteWhenUserMissing() {
        messageService.delete(List.of(1L), null);

        verifyNoInteractions(messageMapper, messageLogService);
    }

    @Test
    void shouldCopyPropertiesFromRequest() {
        MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
        req.setTitle("复制校验");
        req.setContent("内容主体");

        messageService.add(req, List.of());

        ArgumentCaptor<MessageDO> captor = ArgumentCaptor.forClass(MessageDO.class);
        verify(messageMapper).insert(captor.capture());
        assertEquals("复制校验", captor.getValue().getTitle());
        assertEquals("内容主体", captor.getValue().getContent());
        webSocketUtilsMock.verify(() -> WebSocketUtils.sendMessage("1"));
        stpUtilMock.verify(() -> StpUtil.getTokenValueListByLoginId(any()), never());
    }

    private void stubReadAllCandidates(List<Long> candidates) {
        when(messageMapper.selectReadCandidateIds(any(), eq(500))).thenAnswer(inv -> {
            Long lastId = inv.getArgument(0);
            int start = 0;
            if (lastId != null) {
                while (start < candidates.size() && candidates.get(start) <= lastId) {
                    start++;
                }
            }
            if (start == candidates.size()) {
                return List.of();
            }
            return candidates.subList(start, Math.min(start + 500, candidates.size()));
        });
    }

    private void runCallbackWithLocalMocks(TransactionSynchronization callback,
        AtomicInteger pushes, AtomicReference<Throwable> failure, CountDownLatch ready) {
        try (MockedStatic<StpUtil> localStp = mockStatic(StpUtil.class);
            MockedStatic<WebSocketUtils> localWs = mockStatic(WebSocketUtils.class)) {
            localStp.when(() -> StpUtil.getTokenValueListByLoginId(any()))
                .thenReturn(List.of("t1"));
            localWs.when(() -> WebSocketUtils.sendMessageToAll(eq("t1"), any())).thenAnswer(inv -> {
                pushes.incrementAndGet();
                return null;
            });
            if (ready != null) {
                ready.countDown();
            }
            callback.afterCommit();
        } catch (Throwable t) {
            failure.compareAndSet(null, t);
        }
    }

    private void awaitThreadWaitingOnMonitor(Thread owner, Thread waiting, Object expectedLock)
        throws InterruptedException {
        ThreadMXBean bean = ManagementFactory.getThreadMXBean();
        int lockIdentity = System.identityHashCode(expectedLock);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            ThreadInfo waitingInfo = bean.getThreadInfo(waiting.getId());
            if (waitingInfo != null && waitingInfo.getThreadState() == Thread.State.BLOCKED
                && waitingInfo.getLockOwnerId() == owner.getId()
                && waitingInfo.getLockInfo() != null
                && waitingInfo.getLockInfo().getIdentityHashCode() == lockIdentity
                && ownerHoldsMonitor(bean, owner, lockIdentity)) {
                return;
            }
            if (!waiting.isAlive()) {
                throw new AssertionError("等待同用户推送锁的线程提前结束");
            }
            if (Thread.interrupted()) {
                throw new InterruptedException("等待同用户推送锁被中断");
            }
            LockSupport.parkNanos(TimeUnit.MILLISECONDS.toNanos(1));
            if (Thread.interrupted()) {
                throw new InterruptedException("等待同用户推送锁被中断");
            }
        }
        throw new AssertionError("等待同用户推送锁阻塞超时");
    }

    private boolean ownerHoldsMonitor(ThreadMXBean bean, Thread owner, int lockIdentity) {
        if (!bean.isObjectMonitorUsageSupported()) {
            return true;
        }
        ThreadInfo[] ownerInfos = bean.getThreadInfo(new long[] {owner.getId()}, true, false);
        ThreadInfo ownerInfo = ownerInfos.length > 0 ? ownerInfos[0] : null;
        if (ownerInfo == null || ownerInfo.getLockedMonitors() == null) {
            return false;
        }
        for (MonitorInfo monitor : ownerInfo.getLockedMonitors()) {
            if (monitor.getIdentityHashCode() == lockIdentity) {
                return true;
            }
        }
        return false;
    }

    private void joinQuietly(Thread thread) {
        if (thread.getState() == Thread.State.NEW) {
            return;
        }
        try {
            thread.join(5000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private Map<?, ?> unreadPushLocks() {
        return (Map<?, ?>) ReflectionTestUtils.getField(messageService, "unreadPushLocks");
    }
}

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.AbstractWrapper;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.continew.admin.system.mapper.MessageLogMapper;
import top.continew.admin.system.model.entity.MessageLogDO;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

/**
 * 消息日志业务单元测试。
 *
 * <p>覆盖已读记录的按用户增量写入与已删除记录防复活、按用户个人删除的
 * 幂等标记与空列表守卫。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class MessageLogServiceImplTest {

    private static final long USER_ID = 9L;

    private MessageLogMapper messageLogMapper;
    private MessageLogServiceImpl messageLogService;

    @BeforeEach
    void setUp() {
        // 真实链式 wrapper 依赖实体元数据推导列名，须先注册 TableInfo
        TableInfoHelper
            .initTableInfo(new MapperBuilderAssistant(new MybatisConfiguration(), MessageLogDO.class
                .getName()), MessageLogDO.class);
        messageLogMapper = mock(MessageLogMapper.class);
        messageLogService = new MessageLogServiceImpl(messageLogMapper);
    }

    @AfterEach
    void tearDown() {
        TableInfoHelper.remove(MessageLogDO.class);
    }

    @Test
    void shouldInsertReadLogsForEachAbsentMessage() {
        stubExistingLogs(List.of());

        messageLogService.addWithUserId(List.of(1L, 2L, 2L, 3L), USER_ID);

        ArgumentCaptor<List<MessageLogDO>> captor = forMessageLogs();
        verify(messageLogMapper).insert(captor.capture());
        List<Long> messageIds = captor.getValue().stream().map(MessageLogDO::getMessageId).toList();
        assertEquals(List.of(1L, 2L, 3L), messageIds);
        captor.getValue().forEach(log -> {
            assertEquals(USER_ID, log.getUserId());
            assertFalse(log.getIsDeleted(), "已读写入不能把记录标记为已删除");
            assertTrue(log.getReadTime() instanceof LocalDateTime, "已读时间必须写入");
        });
    }

    @Test
    void shouldFillReadTimeForExistingLiveUnreadLog() {
        MessageLogDO existing = new MessageLogDO(1L, USER_ID, null, false);
        stubExistingLogs(List.of(existing));
        LambdaUpdateChainWrapper<MessageLogDO> updateChain = realUpdateChain();
        when(messageLogMapper.update(isNull(), any())).thenReturn(1);

        messageLogService.addWithUserId(List.of(1L, 2L), USER_ID);

        verify(messageLogMapper).update(isNull(), any());
        ArgumentCaptor<List<MessageLogDO>> insertCaptor = forMessageLogs();
        verify(messageLogMapper).insert(insertCaptor.capture());
        assertEquals(1, insertCaptor.getValue().size());
        MessageLogDO inserted = insertCaptor.getValue().get(0);
        assertEquals(2L, inserted.getMessageId());
        assertEquals(USER_ID, inserted.getUserId());
        assertFalse(inserted.getIsDeleted());
        assertNotNull(inserted.getReadTime());
        // 仅对已存在且未删除的未读记录补写读取时间，缺失记录走插入
        String whereSql = updateChain.getWrapper().getCustomSqlSegment();
        assertTrue(whereSql.contains("message_id IN"), whereSql);
        assertTrue(whereSql.contains("user_id"), whereSql);
        assertTrue(whereSql.contains("is_deleted"), whereSql);
        assertTrue(whereSql.contains("read_time IS NULL"), whereSql);
    }

    @Test
    void shouldNotResurrectDeletedLogWhenMarkingRead() {
        MessageLogDO deleted = new MessageLogDO(1L, USER_ID, null, true);
        stubExistingLogs(List.of(deleted));

        messageLogService.addWithUserId(List.of(1L), USER_ID);

        verify(messageLogMapper, never()).lambdaUpdate();
        verify(messageLogMapper, never()).insert(anyCollection());
    }

    @Test
    void shouldSkipMarkReadWithoutMessageIdsOrUser() {
        messageLogService.addWithUserId(List.of(), USER_ID);
        messageLogService.addWithUserId(List.of(1L), null);
        messageLogService.addWithUserId(Collections.singletonList(null), USER_ID);

        verifyNoInteractions(messageLogMapper);
    }

    @Test
    void shouldInsertDeletedLogsForMessagesWithoutLog() {
        stubExistingLogs(List.of());

        messageLogService.deleteByUserId(List.of(7L, 8L), USER_ID);

        ArgumentCaptor<List<MessageLogDO>> captor = forMessageLogs();
        verify(messageLogMapper).insert(captor.capture());
        List<Long> messageIds = captor.getValue().stream().map(MessageLogDO::getMessageId).toList();
        assertEquals(List.of(7L, 8L), messageIds);
        captor.getValue().forEach(log -> {
            assertTrue(log.getIsDeleted(), "未读消息删除应写入个人删除状态");
            assertNull(log.getReadTime(), "未读消息删除不应伪造已读时间");
        });
    }

    @Test
    void shouldMarkExistingLiveLogDeletedWithoutTouchingSharedMessage() {
        MessageLogDO existing = new MessageLogDO(1L, USER_ID, LocalDateTime.now(), false);
        stubExistingLogs(List.of(existing));
        LambdaUpdateChainWrapper<MessageLogDO> updateChain = realUpdateChain();
        when(messageLogMapper.update(isNull(), any())).thenReturn(1);

        messageLogService.deleteByUserId(List.of(1L, 2L), USER_ID);

        verify(messageLogMapper).update(isNull(), any());
        ArgumentCaptor<List<MessageLogDO>> insertCaptor = forMessageLogs();
        verify(messageLogMapper).insert(insertCaptor.capture());
        assertEquals(1, insertCaptor.getValue().size());
        MessageLogDO inserted = insertCaptor.getValue().get(0);
        assertEquals(2L, inserted.getMessageId());
        assertEquals(USER_ID, inserted.getUserId());
        assertTrue(inserted.getIsDeleted());
        assertNull(inserted.getReadTime());
        assertTrue(updateChain.getWrapper().getSqlSet().contains("is_deleted"),
            updateChain.getWrapper().getSqlSet());
        String whereSql = updateChain.getWrapper().getCustomSqlSegment();
        assertTrue(whereSql.contains("message_id IN"), whereSql);
        assertTrue(whereSql.contains("user_id"), whereSql);
        assertTrue(whereSql.contains("is_deleted"), whereSql);
    }

    @Test
    void shouldBatchLargeReadLogWrites() {
        stubExistingLogs(List.of());
        List<Long> ids = IntStream.rangeClosed(1, 501).mapToObj(Long::valueOf).toList();

        messageLogService.addWithUserId(ids, USER_ID);

        ArgumentCaptor<List<MessageLogDO>> captor = forMessageLogs();
        verify(messageLogMapper, times(2)).insert(captor.capture());
        List<List<MessageLogDO>> batches = captor.getAllValues();
        assertEquals(500, batches.get(0).size());
        assertEquals(1, batches.get(1).size());
        List<Long> actualIds = batches.stream()
            .flatMap(List::stream)
            .map(MessageLogDO::getMessageId)
            .toList();
        assertEquals(ids, actualIds);
        batches.stream().flatMap(List::stream).forEach(log -> {
            assertEquals(USER_ID, log.getUserId());
            assertFalse(log.getIsDeleted());
            assertNotNull(log.getReadTime());
        });
    }

    @Test
    void shouldReadExistingLogFromSecondBatchWithoutReinserting() {
        realQueryChain();
        realUpdateChain();
        long existingMessageId = 1500L;
        MessageLogDO existing = new MessageLogDO(existingMessageId, USER_ID, null, false);
        when(messageLogMapper.selectList(any())).thenReturn(List.of(), List.of(existing));
        when(messageLogMapper.update(isNull(), any())).thenReturn(1);
        List<Long> ids =
            IntStream.rangeClosed(1000, 1500).mapToObj(Long::valueOf).toList();

        messageLogService.addWithUserId(ids, USER_ID);

        ArgumentCaptor<Wrapper<MessageLogDO>> queryCaptor = forWrapper();
        verify(messageLogMapper, times(2)).selectList(queryCaptor.capture());
        Set<Object> firstQueryParams = new java.util.HashSet<>(
            parameters(queryCaptor.getAllValues().get(0)).values());
        Set<Object> secondQueryParams = new java.util.HashSet<>(
            parameters(queryCaptor.getAllValues().get(1)).values());
        assertTrue(firstQueryParams.remove(USER_ID));
        assertTrue(secondQueryParams.remove(USER_ID));
        assertEquals(Set.copyOf(ids.subList(0, 500)), firstQueryParams);
        assertEquals(Set.of(existingMessageId), secondQueryParams);
        ArgumentCaptor<Wrapper<MessageLogDO>> updateCaptor = forWrapper();
        verify(messageLogMapper, times(1)).update(isNull(), updateCaptor.capture());
        LambdaUpdateWrapper<MessageLogDO> updateWrapper =
            (LambdaUpdateWrapper<MessageLogDO>) updateCaptor.getValue();
        assertTrue(updateWrapper.getSqlSet().contains("read_time"));
        String whereSql = updateWrapper.getCustomSqlSegment();
        assertTrue(whereSql.contains("message_id IN"), whereSql);
        assertTrue(whereSql.contains("user_id"), whereSql);
        assertTrue(whereSql.contains("is_deleted"), whereSql);
        assertTrue(whereSql.contains("read_time IS NULL"), whereSql);
        assertTrue(parameters(updateWrapper).values().contains(existingMessageId));
        assertTrue(parameters(updateWrapper).values().contains(USER_ID));
        ArgumentCaptor<List<MessageLogDO>> captor = forMessageLogs();
        verify(messageLogMapper, times(1)).insert(captor.capture());
        List<Long> insertedIds =
            captor.getValue().stream().map(MessageLogDO::getMessageId).toList();
        assertEquals(500, insertedIds.size());
        assertEquals(ids.subList(0, 500), insertedIds);
    }

    @Test
    void shouldBatchLargeDeleteLogWrites() {
        stubExistingLogs(List.of());
        List<Long> ids = IntStream.rangeClosed(1, 501).mapToObj(Long::valueOf).toList();

        messageLogService.deleteByUserId(ids, USER_ID);

        ArgumentCaptor<List<MessageLogDO>> captor = forMessageLogs();
        verify(messageLogMapper, times(2)).insert(captor.capture());
        List<List<MessageLogDO>> batches = captor.getAllValues();
        assertEquals(500, batches.get(0).size());
        assertEquals(1, batches.get(1).size());
        List<Long> actualIds = batches.stream()
            .flatMap(List::stream)
            .map(MessageLogDO::getMessageId)
            .toList();
        assertEquals(ids, actualIds);
        batches.stream().flatMap(List::stream).forEach(log -> {
            assertEquals(USER_ID, log.getUserId());
            assertTrue(log.getIsDeleted());
            assertNull(log.getReadTime());
        });
    }

    @Test
    void shouldBeIdempotentWhenDeletingAlreadyDeletedLog() {
        MessageLogDO deleted = new MessageLogDO(1L, USER_ID, LocalDateTime.now(), true);
        stubExistingLogs(List.of(deleted));

        messageLogService.deleteByUserId(List.of(1L), USER_ID);

        verify(messageLogMapper, never()).lambdaUpdate();
        verify(messageLogMapper, never()).insert(anyCollection());
    }

    @Test
    void shouldSkipPersonalDeleteWithoutMessageIdsOrUser() {
        messageLogService.deleteByUserId(List.of(), USER_ID);
        messageLogService.deleteByUserId(List.of(1L), null);

        verifyNoInteractions(messageLogMapper);
    }

    private void stubExistingLogs(List<MessageLogDO> existingLogs) {
        realQueryChain();
        when(messageLogMapper.selectList(any())).thenReturn(existingLogs);
    }

    private LambdaQueryChainWrapper<MessageLogDO> realQueryChain() {
        when(messageLogMapper.currentEntityClass()).thenReturn((Class) MessageLogDO.class);
        when(messageLogMapper.lambdaQuery()).thenCallRealMethod();
        return messageLogMapper.lambdaQuery();
    }

    private LambdaUpdateChainWrapper<MessageLogDO> realUpdateChain() {
        when(messageLogMapper.currentEntityClass()).thenReturn((Class) MessageLogDO.class);
        when(messageLogMapper.lambdaUpdate()).thenCallRealMethod();
        LambdaUpdateChainWrapper<MessageLogDO> chain = messageLogMapper.lambdaUpdate();
        doReturn(chain).when(messageLogMapper).lambdaUpdate();
        return chain;
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<List<MessageLogDO>> forMessageLogs() {
        return ArgumentCaptor.forClass((Class) List.class);
    }

    @SuppressWarnings("unchecked")
    private ArgumentCaptor<Wrapper<MessageLogDO>> forWrapper() {
        return ArgumentCaptor.forClass((Class) Wrapper.class);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Map<String, Object> parameters(Wrapper<MessageLogDO> wrapper) {
        wrapper.getSqlSegment();
        return ((AbstractWrapper) wrapper).getParamNameValuePairs();
    }
}

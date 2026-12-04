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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;
import org.redisson.api.RLocalCachedMap;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.LocalCachedMapOptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import top.continew.admin.system.model.entity.DictItemDO;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import javax.sql.DataSource;

/**
 * 数据库字典的本地命中、跨实例回填与提交后失效顺序。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DictItemCacheTest {

    private static final String CODE = "test_dict";
    private final RLock lock = mock(RLock.class);
    private final RLocalCachedMap<String, List<DictItemDO>> firstMap = mock();
    private final RLocalCachedMap<String, List<DictItemDO>> secondMap = mock();
    private final Map<String, List<DictItemDO>> firstLocal = new ConcurrentHashMap<>();

    @Test
    void coldReadFallsBackToDatabaseWhenTheFillLockIsUnavailable() {
        DictItemCache cache = node(firstMap, firstLocal);
        doThrow(new IllegalStateException("redis down")).when(lock).lock();
        List<DictItemDO> database = rows("Database");
        assertThat(cache.get(CODE, () -> database)).isSameAs(database);
        verify(firstMap, never()).get(CODE);
    }

    @Test
    void coldReadFallsBackToDatabaseWhenTheRemoteCacheIsUnreadable() {
        DictItemCache cache = node(firstMap, firstLocal);
        when(firstMap.get(CODE)).thenThrow(new IllegalStateException("redis down"));
        List<DictItemDO> database = rows("Database");
        assertThat(cache.get(CODE, () -> database)).isSameAs(database);
        verify(lock).unlock();
    }

    @Test
    void coldReadReturnsDatabaseRowsWhenFillingTheSharedCacheFails() {
        DictItemCache cache = node(firstMap, firstLocal);
        when(firstMap.get(CODE)).thenReturn(null);
        when(firstMap.fastPut(eq(CODE), any())).thenThrow(new IllegalStateException("redis down"));
        List<DictItemDO> database = rows("Database");
        assertThat(cache.get(CODE, () -> database)).isEqualTo(database);
        verify(lock).unlock();
    }

    @Test
    void hotReadsNeverLockAndTransactionsNeverPublishTheirSnapshots() {
        DictItemCache cache = node(firstMap, firstLocal);
        List<DictItemDO> shared = rows("Committed");
        List<DictItemDO> privateRows = rows("Uncommitted");
        firstLocal.put(CODE, shared);
        Supplier<List<DictItemDO>> loader = mock();
        assertThat(cache.get(CODE, loader)).isSameAs(shared);
        verifyNoInteractions(loader);
        TransactionSynchronizationManager.setActualTransactionActive(true);
        try {
            assertThat(cache.get(CODE, () -> privateRows)).isSameAs(privateRows);
        } finally {
            TransactionSynchronizationManager.setActualTransactionActive(false);
        }
        assertThat(cache.get(CODE, loader)).isSameAs(shared);
        verifyNoInteractions(lock);
        verify(firstMap, never()).get(CODE);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void aSlowDatabaseFillOrRedisPromotionFinishesBeforeAnotherNodesInvalidation(boolean redisHit)
        throws Exception {
        DictItemCache reader = node(firstMap, firstLocal);
        DictItemCache writer = node(secondMap, new ConcurrentHashMap<>());
        AtomicReference<List<DictItemDO>> database = new AtomicReference<>(rows("Original"));
        AtomicReference<List<DictItemDO>> remote =
            new AtomicReference<>(redisHit ? database.get() : null);
        CountDownLatch snapshotTaken = new CountDownLatch(1);
        CountDownLatch writerAtLock = new CountDownLatch(1);
        ReentrantLock mutex = new ReentrantLock();
        doAnswer(call -> {
            if (mutex.isLocked()) {
                writerAtLock.countDown();
            }
            mutex.lock();
            return null;
        }).when(lock).lock();
        doAnswer(call -> {
            mutex.unlock();
            return null;
        }).when(lock).unlock();
        when(firstMap.get(CODE)).thenAnswer(call -> {
            List<DictItemDO> value = remote.get();
            if (value != null) {
                snapshotTaken.countDown();
                assertThat(writerAtLock.await(5, TimeUnit.SECONDS)).isTrue();
                firstLocal.put(CODE, value);
            }
            return value;
        });
        when(firstMap.fastPut(eq(CODE), any())).thenAnswer(call -> {
            List<DictItemDO> value = call.getArgument(1);
            firstLocal.put(CODE, value);
            remote.set(value);
            return true;
        });
        when(secondMap.delete()).thenAnswer(call -> {
            firstLocal.clear();
            return remote.getAndSet(null) != null;
        });
        ExecutorService workers = Executors.newFixedThreadPool(2);
        try {
            Future<List<DictItemDO>> filling = workers.submit(() -> reader.get(CODE, () -> {
                List<DictItemDO> value = database.get();
                snapshotTaken.countDown();
                await(writerAtLock);
                return value;
            }));
            assertThat(snapshotTaken.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> committing = workers.submit(() -> {
                database.set(rows("Current"));
                writer.clear();
            });
            assertThat(filling.get(5, TimeUnit.SECONDS)).extracting(DictItemDO::getLabelEn)
                .containsExactly("Original");
            committing.get(5, TimeUnit.SECONDS);
            assertThat(reader.get(CODE, database::get)).extracting(DictItemDO::getLabelEn)
                .containsExactly("Current");
            assertThat(remote.get()).extracting(DictItemDO::getLabelEn).containsExactly("Current");
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    void invalidationRunsOnlyOnCommitAndAlsoClearsLocalCopiesIfRedisHasExpired() {
        DictItemCache cache = node(firstMap, firstLocal);
        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.evict(CODE);
            List<TransactionSynchronization> synchronizations =
                TransactionSynchronizationManager.getSynchronizations();
            verifyNoInteractions(lock);
            synchronizations.forEach(
                sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
            verify(firstMap, never()).fastRemove(CODE);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.evict(CODE);
            verifyNoInteractions(lock);
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
            verify(firstMap).fastRemove(CODE);
            verify(firstMap).clearLocalCache();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    void committedWriteSurvivesInvalidationFailureAndRecoveryReplacesStaleEntries(Failure at)
        throws SQLException {
        DictItemCache cache = node(firstMap, firstLocal);
        firstLocal.put(CODE, rows("Original"));
        String sql = "UPDATE sys_dict_item SET label_en = ? WHERE id = ?";
        DataSource source = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement update = mock(PreparedStatement.class);
        when(source.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(sql)).thenReturn(update);
        when(update.executeUpdate()).thenReturn(1);
        JdbcTemplate jdbc = new JdbcTemplate(source);
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        failOnce(at);

        Integer affected = tx.execute(status -> {
            int changed = jdbc.update(sql, "Current", 1L);
            cache.evict(CODE);
            return changed;
        });

        assertThat(affected).isEqualTo(1);
        InOrder order = inOrder(update, connection, lock);
        order.verify(update).executeUpdate();
        order.verify(connection).commit();
        order.verify(lock).lock();
        verify(connection, never()).rollback();
        when(firstMap.delete()).thenThrow(new IllegalStateException()).thenAnswer(call -> {
            firstLocal.clear();
            return true;
        });
        cache.retryPendingInvalidation();
        List<DictItemDO> current = rows("Current");
        assertThat(cache.get(CODE, () -> current)).isSameAs(current);
        verify(firstMap, never()).get(CODE);
        verify(firstMap, never()).fastPut(eq(CODE), any());
        cache.retryPendingInvalidation();
        assertThat(cache.get(CODE, () -> current)).isEqualTo(current);
        verify(firstMap).fastPut(CODE, current);
        cache.retryPendingInvalidation();
        verify(firstMap, times(2)).delete();
    }

    @ParameterizedTest
    @EnumSource(Failure.class)
    void explicitEvictionReportsTheOriginalFailure(Failure at) {
        DictItemCache cache = node(firstMap, firstLocal);
        RuntimeException failure = failOnce(at);
        assertThatThrownBy(() -> cache.evict(CODE)).isSameAs(failure);
        cache.retryPendingInvalidation();
        verify(firstMap, never()).delete();
    }

    @Test
    void aWaitingColdReadBypassesStaleDataAfterACommittedEvictionFails() {
        DictItemCache cache = node(firstMap, firstLocal);
        List<DictItemDO> current = rows("Committed");
        AtomicReference<List<DictItemDO>> atUnlock = new AtomicReference<>();
        when(firstMap.get(CODE)).thenReturn(rows("Previous"));
        when(firstMap.fastRemove(CODE)).thenThrow(new IllegalStateException());
        doAnswer(call -> {
            commitEviction(cache);
            return null;
        }).doNothing().when(lock).lock();
        doAnswer(call -> {
            atUnlock.set(cache.get(CODE, () -> current));
            return null;
        }).doNothing().when(lock).unlock();

        assertThat(cache.get(CODE, () -> current)).isSameAs(current);
        assertThat(atUnlock.get()).isSameAs(current);
        verify(firstMap, never()).get(CODE);
        verify(firstMap, never()).fastPut(eq(CODE), any());
    }

    @Test
    void recoveryDoesNotForgetASecondFailedCommit() {
        DictItemCache cache = node(firstMap, firstLocal);
        firstLocal.put(CODE, rows("Original"));
        when(firstMap.fastRemove(CODE)).thenThrow(new IllegalStateException());
        commitEviction(cache);
        when(firstMap.delete()).thenAnswer(call -> {
            commitEviction(cache);
            return true;
        }).thenReturn(true);
        cache.retryPendingInvalidation();
        List<DictItemDO> current = rows("Second commit");
        assertThat(cache.get(CODE, () -> current)).isSameAs(current);
        cache.retryPendingInvalidation();
        verify(firstMap, times(2)).delete();
    }

    private static void commitEviction(DictItemCache cache) {
        TransactionSynchronizationManager.initSynchronization();
        try {
            cache.evict(CODE);
            TransactionSynchronizationManager.getSynchronizations()
                .forEach(TransactionSynchronization::afterCommit);
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private RuntimeException failOnce(Failure at) {
        RuntimeException failure = new IllegalStateException();
        switch (at) {
            case LOCK -> doThrow(failure).doNothing().when(lock).lock();
            case EVICT -> when(firstMap.fastRemove(CODE)).thenThrow(failure).thenReturn(1L);
            case UNLOCK -> doThrow(failure).doNothing().when(lock).unlock();
            default -> throw new AssertionError(at);
        }
        return failure;
    }

    private DictItemCache node(RLocalCachedMap<String, List<DictItemDO>> map,
        Map<String, List<DictItemDO>> local) {
        RedissonClient redis = mock(RedissonClient.class);
        when(redis.<String, List<DictItemDO>>getLocalCachedMap(any(LocalCachedMapOptions.class)))
            .thenReturn(map);
        when(redis.getLock("DICT_V2:fill-lock")).thenReturn(lock);
        when(map.getCachedMap()).thenReturn(local);
        return new DictItemCache(redis);
    }

    private static List<DictItemDO> rows(String label) {
        DictItemDO row = new DictItemDO();
        row.setLabelEn(label);
        return List.of(row);
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private enum Failure {
        LOCK, EVICT, UNLOCK
    }
}

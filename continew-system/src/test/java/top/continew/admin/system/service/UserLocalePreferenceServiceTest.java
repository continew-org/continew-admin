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
import static org.mockito.Answers.CALLS_REAL_METHODS;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.ParameterMapping;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import top.continew.admin.system.controller.UserProfileController;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.req.user.UserLocaleUpdateReq;
import top.continew.admin.system.service.UserLocalePreferenceService.Account;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.config.TenantProvider;
import top.continew.starter.extension.tenant.context.TenantContext;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * 账号语言偏好的读穿、失效及事务边界
 *
 * @author Charles7c
 * @since 5.0.0
 */
class UserLocalePreferenceServiceTest {

    private final UserMapper users = mock(UserMapper.class);
    private final RedissonClient redis = mock(RedissonClient.class);
    private final PlatformTransactionManager transactions = mock(PlatformTransactionManager.class);
    private final TransactionStatus status = new SimpleTransactionStatus();
    private final RBucket<String> bucket = mock();
    private final RLock lock = mock(RLock.class);
    private final Account account = new Account(8L, null);
    private final UserLocalePreferenceService service =
        new UserLocalePreferenceService(users, redis, transactions, new StaticMessageSource());

    @BeforeEach
    void setUp() throws InterruptedException {
        when(redis.<String>getBucket("USER:LOCALE:single:8", StringCodec.INSTANCE))
            .thenReturn(bucket);
        when(redis.getLock("USER:LOCALE:single:8:lock")).thenReturn(lock);
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenReturn(true);
        when(transactions.getTransaction(any())).thenReturn(status);
    }

    @Test
    void hotAndUnsetValuesDoNotReadTheUserTableOrLock() {
        when(bucket.get()).thenReturn("en-US", "");
        assertThat(service.find(account)).isEqualTo(Locale.US);
        assertThat(service.find(account)).isNull();
        verifyNoInteractions(users, lock);
    }

    @Test
    void coldLookupCachesUnsetAndRechecksAfterAcquiringLock() {
        when(bucket.get()).thenReturn(null, null, null, "zh-CN");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(true);
            assertThat(service.find(account)).isNull();
            assertThat(service.find(account)).isEqualTo(Locale.SIMPLIFIED_CHINESE);
        }
        verify(users).selectLocale(8L);
        verify(bucket).set("", Duration.ofMinutes(30));
    }

    @Test
    void coldReadUsesVerifiedTenantEvenWhenOuterRequestIgnoresTenants() {
        when(redis.<String>getBucket("USER:LOCALE:3:8", StringCodec.INSTANCE)).thenReturn(bucket);
        when(redis.getLock("USER:LOCALE:3:8:lock")).thenReturn(lock);
        TenantContext verifiedTenant = new TenantContext();
        verifiedTenant.setTenantId(3L);
        TenantProvider provider = mock(TenantProvider.class);
        when(provider.getByTenantId("3", false)).thenReturn(verifiedTenant);
        when(users.selectLocale(8L)).thenAnswer(invocation -> {
            assertThat(TenantContextHolder.isIgnore()).isFalse();
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(3L);
            return "en-US";
        });
        try (MockedStatic<SpringUtil> spring = mockStatic(SpringUtil.class);
            MockedStatic<TenantContextHolder> tenant =
                mockStatic(TenantContextHolder.class, CALLS_REAL_METHODS)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(false);
            spring.when(() -> SpringUtil.getBean(TenantProvider.class)).thenReturn(provider);
            TenantContextHolder.setIgnore(true);
            assertThat(service.find(new Account(8L, 3L))).isEqualTo(Locale.US);
            assertThat(TenantContextHolder.isIgnore()).isTrue();
        } finally {
            TenantContextHolder.clear();
        }
        verify(bucket).set("en-US", Duration.ofMinutes(30));
    }

    @Test
    void invalidatesBeforeWritingAndReleasesAfterCommitIncludingIdempotentWrites() {
        when(users.selectLocale(8L)).thenReturn("en-US");
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(true);
            service.update(account, "en_US");
        }
        InOrder order = inOrder(bucket, users, transactions, lock);
        order.verify(bucket).delete();
        order.verify(users).updateLocale(8L, "en-US");
        order.verify(users).selectLocale(8L);
        order.verify(transactions).commit(status);
        order.verify(lock).unlock();
    }

    @Test
    void builtInProfileWritesOnlyItsOwnLocale() {
        Account owner = new Account(1L, null);
        when(redis.getLock("USER:LOCALE:single:1:lock")).thenReturn(lock);
        when(redis.<String>getBucket("USER:LOCALE:single:1", StringCodec.INSTANCE))
            .thenReturn(bucket);
        when(users.updateLocale(1L, "en-US")).thenReturn(1);
        UserService profiles = mock(UserService.class);
        UserProfileController controller =
            new UserProfileController(profiles, service, mock(), mock());
        singleTenant(() -> {
            controller.updateLocale(new UserLocaleUpdateReq("en"), owner);
            return null;
        });
        verify(users).updateLocale(1L, "en-US");
        verifyNoMoreInteractions(users);
        verifyNoInteractions(profiles);

        Configuration configuration = new Configuration();
        configuration.addMapper(UserMapper.class);
        BoundSql sql =
            configuration.getMappedStatement(UserMapper.class.getName() + ".updateLocale")
                .getBoundSql(Map.of("id", owner.userId(), "locale", "en-US"));
        assertThat(sql.getSql())
            .isEqualTo("UPDATE sys_user SET locale = ? WHERE id = ? AND deleted = 0");
        assertThat(sql.getParameterMappings()).extracting(ParameterMapping::getProperty)
            .containsExactly("locale", "id");
    }

    @Test
    void slowColdReadCannotRefillAnOlderValueAfterAnotherDeviceCommits() throws Exception {
        AtomicReference<String> stored = new AtomicReference<>("zh-CN");
        AtomicReference<String> cached = new AtomicReference<>();
        CountDownLatch snapshotTaken = new CountDownLatch(1);
        CountDownLatch writerAtLock = new CountDownLatch(1);
        ReentrantLock mutex = new ReentrantLock();
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenAnswer(call -> {
            if (mutex.isLocked()) {
                writerAtLock.countDown();
            }
            return mutex.tryLock(2, TimeUnit.SECONDS);
        });
        doAnswer(call -> {
            mutex.unlock();
            return null;
        }).when(lock).unlock();
        when(bucket.get()).thenAnswer(call -> cached.get());
        when(bucket.delete()).thenAnswer(call -> cached.getAndSet(null) != null);
        doAnswer(call -> {
            cached.set(call.getArgument(0));
            return null;
        }).when(bucket).set(anyString(), any(Duration.class));
        when(users.selectLocale(8L)).thenAnswer(call -> {
            String snapshot = stored.get();
            if ("zh-CN".equals(snapshot)) {
                snapshotTaken.countDown();
                assertThat(writerAtLock.await(5, TimeUnit.SECONDS)).isTrue();
            }
            return snapshot;
        });
        when(users.updateLocale(8L, "en-US")).thenReturn(1);
        doAnswer(call -> {
            stored.set("en-US");
            return null;
        }).when(transactions).commit(status);
        ExecutorService devices = Executors.newFixedThreadPool(2);
        try {
            Future<Locale> reader = devices.submit(() -> singleTenant(() -> service.find(account)));
            assertThat(snapshotTaken.await(5, TimeUnit.SECONDS)).isTrue();
            Future<?> writer = devices.submit(() -> singleTenant(() -> {
                service.update(account, "en");
                return null;
            }));
            assertThat(reader.get(5, TimeUnit.SECONDS)).isEqualTo(Locale.SIMPLIFIED_CHINESE);
            writer.get(5, TimeUnit.SECONDS);
            assertThat(singleTenant(() -> service.find(account))).isEqualTo(Locale.US);
            assertThat(cached.get()).isEqualTo("en-US");
        } finally {
            devices.shutdownNow();
        }
    }

    private <T> T singleTenant(Supplier<T> work) {
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(true);
            return work.get();
        }
    }

    @Test
    void missingUserRollsBackBeforeUnlock() {
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(true);
            assertThatThrownBy(() -> service.update(account, "en"))
                .isInstanceOf(BusinessException.class);
        }
        InOrder order = inOrder(transactions, lock);
        order.verify(transactions).rollback(status);
        order.verify(lock).unlock();
    }

    @Test
    void failureBeforeCommitDoesNotClaimSuccessButUnlockFailureCannotUndoCommit() {
        when(users.updateLocale(8L, "en-US")).thenThrow(new IllegalStateException("db"))
            .thenReturn(1);
        doThrow(new IllegalStateException("redis")).when(lock).unlock();
        try (MockedStatic<TenantContextHolder> tenant = mockStatic(TenantContextHolder.class)) {
            tenant.when(TenantContextHolder::isTenantDisabled).thenReturn(true);
            assertThatThrownBy(() -> service.update(account, "en"))
                .isInstanceOf(IllegalStateException.class).hasMessage("db");
            service.update(account, "en");
        }
        verify(transactions).rollback(status);
        verify(transactions).commit(status);
    }

    @Test
    void refusesUnknownValuesAndNeverWritesWhenInvalidationFails() {
        assertThatThrownBy(() -> service.update(account, "fr"))
            .isInstanceOf(BusinessException.class);
        verifyNoInteractions(redis);
        when(bucket.delete()).thenThrow(new IllegalStateException("redis"));
        assertThatThrownBy(() -> service.update(account, "zh"))
            .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(users, transactions);
        verify(lock).unlock();
    }

    @Test
    void failedHotReadOrBusyLockDoesNotQueryTheDatabase() throws InterruptedException {
        when(bucket.get()).thenThrow(new IllegalStateException("redis")).thenReturn(null);
        assertThat(service.find(account)).isNull();
        when(lock.tryLock(2, TimeUnit.SECONDS)).thenReturn(false);
        assertThat(service.find(account)).isNull();
        assertThatThrownBy(() -> service.update(account, "en"))
            .isInstanceOf(BusinessException.class);
        verifyNoInteractions(users, transactions);
        verify(lock, never()).unlock();
    }
}

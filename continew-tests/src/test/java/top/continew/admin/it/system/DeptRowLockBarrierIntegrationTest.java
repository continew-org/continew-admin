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

package top.continew.admin.it.system;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 部门行锁双事务屏障集成测试
 *
 * <p>
 * 两个独立事务按升序锁定同一组部门行：后开始的事务必须等待先持有行锁的事务提交，
 * 证明部门写入使用的 {@code FOR UPDATE} 是真实业务行锁，而不是可被认证策略锁替代的进程内标记。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class DeptRowLockBarrierIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long LOW_DEPT_ID = 990000000000030001L;
    private static final Long HIGH_DEPT_ID = 990000000000030002L;

    @Autowired
    private DeptMapper deptMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @AfterEach
    void removeProbeData() {
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?)", LOW_DEPT_ID, HIGH_DEPT_ID);
    }

    @Test
    void lockingSameRowsInAscendingOrderShouldSerializeTwoTransactions() throws Exception {
        this.insertDept(LOW_DEPT_ID, "qa_lock_low");
        this.insertDept(HIGH_DEPT_ID, "qa_lock_high");
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch firstLocked = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch secondAttempting = new CountDownLatch(1);
        CountDownLatch secondLocked = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> first =
                executor.submit(() -> transactionTemplate.executeWithoutResult(status -> TenantUtils
                    .execute(DEFAULT_TENANT_ID, () -> {
                        deptMapper.selectByIdsForUpdate(List.of(LOW_DEPT_ID, HIGH_DEPT_ID));
                        firstLocked.countDown();
                        this.await(releaseFirst);
                    })));
            assertThat(firstLocked.await(5, TimeUnit.SECONDS)).isTrue();

            Future<?> second =
                executor.submit(() -> transactionTemplate.executeWithoutResult(status -> TenantUtils
                    .execute(DEFAULT_TENANT_ID, () -> {
                        secondAttempting.countDown();
                        deptMapper.selectByIdsForUpdate(List.of(LOW_DEPT_ID, HIGH_DEPT_ID));
                        secondLocked.countDown();
                    })));
            assertThat(secondAttempting.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(secondLocked.await(700, TimeUnit.MILLISECONDS))
                .as("先持有行锁的事务提交前后开始的事务应被阻塞")
                .isFalse();

            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            assertThat(secondLocked.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    private void insertDept(Long id, String name) {
        jdbcTemplate.update(
            "INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, is_system, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, 0, '0', 999, 1, b'0', 1, NOW(), 0, ?)",
            id, name, DEFAULT_TENANT_ID);
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

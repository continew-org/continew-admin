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

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.model.req.DeptReq;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.UserService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

/**
 * 部门行锁与业务路径双事务屏障集成测试
 *
 * <p>
 * 先用一个持有用户行锁的阻塞事务固定写入方的事务位置，再让部门删除、迁移或禁用提交，
 * 最后释放阻塞并验证写入方按锁后的当前读重新判定。覆盖删除与迁入、迁移移出与迁入、
 * 禁用与迁入三类竞争，断言失败方无写入副作用。等待检测通过
 * {@code information_schema.processlist} 轮询，不使用固定睡眠。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class DeptRowLockBarrierIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long OPERATOR_ID = 990000000000030001L;

    private static final Long LOW_DEPT_ID = 990000000000030101L;
    private static final Long HIGH_DEPT_ID = 990000000000030102L;

    private static final Long MOVE_IN_SOURCE_ID = 990000000000030201L;
    private static final Long MOVE_IN_TARGET_ID = 990000000000030202L;
    private static final Long MOVE_IN_USER_ID = 990000000000030203L;
    private static final Long MOVE_IN_ROLE_ID = 990000000000030204L;

    private static final Long MOVE_OUT_OWNER_ID = 990000000000030301L;
    private static final Long MOVE_OUT_PARENT_ID = 990000000000030302L;
    private static final Long MOVE_OUT_TARGET_ID = 990000000000030303L;
    private static final Long MOVE_OUT_USER_ID = 990000000000030304L;
    private static final Long MOVE_OUT_ROLE_ID = 990000000000030305L;

    private static final Long DISABLE_SOURCE_ID = 990000000000030401L;
    private static final Long DISABLE_TARGET_ID = 990000000000030402L;
    private static final Long DISABLE_USER_ID = 990000000000030403L;
    private static final Long DISABLE_ROLE_ID = 990000000000030404L;

    private static final String USERNAME_PREFIX = "qa_barrier_" + System.nanoTime() + "_";

    @Autowired
    private DeptMapper deptMapper;

    @Autowired
    private DeptService deptService;

    @Autowired
    private UserService userService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUpLoginContext() {
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(OPERATOR_ID);
    }

    @AfterEach
    void removeProbeData() {
        StpUtil.logout(OPERATOR_ID);
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id IN (?, ?, ?)",
            MOVE_IN_USER_ID, MOVE_OUT_USER_ID, DISABLE_USER_ID);
        jdbcTemplate.update("DELETE FROM sys_user WHERE id IN (?, ?, ?)", MOVE_IN_USER_ID,
            MOVE_OUT_USER_ID, DISABLE_USER_ID);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id IN (?, ?, ?)", MOVE_IN_ROLE_ID,
            MOVE_OUT_ROLE_ID, DISABLE_ROLE_ID);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?, ?)", LOW_DEPT_ID,
            HIGH_DEPT_ID, MOVE_IN_SOURCE_ID);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?, ?)", MOVE_IN_TARGET_ID,
            MOVE_OUT_OWNER_ID, MOVE_OUT_PARENT_ID);
        jdbcTemplate.update("DELETE FROM sys_dept WHERE id IN (?, ?, ?)", MOVE_OUT_TARGET_ID,
            DISABLE_SOURCE_ID, DISABLE_TARGET_ID);
    }

    @Test
    void lockingSameRowsInAscendingOrderShouldSerializeTwoTransactions() throws Exception {
        this.insertDept(LOW_DEPT_ID, "qa_lock_low", 0L, "0", DisEnableStatusEnum.ENABLE);
        this.insertDept(HIGH_DEPT_ID, "qa_lock_high", 0L, "0", DisEnableStatusEnum.ENABLE);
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
            Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .until(() -> this.waitingDeptLockCount() > 0);
            assertThat(secondLocked.getCount())
                .as("先持有行锁的事务提交前后开始的事务应被阻塞")
                .isEqualTo(1L);

            releaseFirst.countDown();
            first.get(5, TimeUnit.SECONDS);
            second.get(5, TimeUnit.SECONDS);
            assertThat(secondLocked.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            releaseFirst.countDown();
            executor.shutdownNow();
        }
    }

    @Test
    void userMoveInShouldWaitForDeptDeleteAndRejectAfterCommit() throws Exception {
        this.seedMoveInProbe();
        Throwable error = this.runBlockedMoveIn(MOVE_IN_SOURCE_ID, DataScopeEnum.ALL,
            MOVE_IN_TARGET_ID, MOVE_IN_USER_ID, MOVE_IN_ROLE_ID,
            () -> this.runAsSuperAdmin(() -> deptService.delete(List
                .of(MOVE_IN_TARGET_ID))));

        assertThat(error).isInstanceOf(BusinessException.class)
            .hasMessage("所选部门不存在、已删除或不属于当前租户");
        assertThat(this.deptIdOf(MOVE_IN_USER_ID)).isEqualTo(MOVE_IN_SOURCE_ID);
    }

    @Test
    void userMoveInShouldWaitForParentMoveOutAndRejectAfterCommit() throws Exception {
        this.seedMoveOutProbe();
        Throwable error = this.runBlockedMoveIn(MOVE_OUT_OWNER_ID, DataScopeEnum.DEPT_AND_CHILD,
            MOVE_OUT_TARGET_ID, MOVE_OUT_USER_ID, MOVE_OUT_ROLE_ID,
            () -> this.runAsSuperAdmin(() -> deptService.update(
                this.deptReq("qa_barrier_parent", 1L, DisEnableStatusEnum.ENABLE),
                MOVE_OUT_PARENT_ID)));

        assertThat(error).isInstanceOf(BusinessException.class)
            .hasMessage("所选部门超出当前用户可管理的组织范围");
        assertThat(this.deptIdOf(MOVE_OUT_USER_ID)).isEqualTo(MOVE_OUT_OWNER_ID);
    }

    @Test
    void userMoveInShouldWaitForDeptDisableAndRejectAfterCommit() throws Exception {
        this.seedDisableProbe();
        Throwable error = this.runBlockedMoveIn(DISABLE_SOURCE_ID, DataScopeEnum.ALL,
            DISABLE_TARGET_ID, DISABLE_USER_ID, DISABLE_ROLE_ID,
            () -> this.runAsSuperAdmin(() -> deptService.update(
                this.deptReq("qa_barrier_disable_target", 0L, DisEnableStatusEnum.DISABLE),
                DISABLE_TARGET_ID)));

        assertThat(error).isInstanceOf(BusinessException.class)
            .hasMessage("目标部门已禁用，请选择启用状态的部门");
        assertThat(this.deptIdOf(DISABLE_USER_ID)).isEqualTo(DISABLE_SOURCE_ID);
    }

    /**
     * 阻塞迁入方并执行竞争事务，释放后返回迁入结果
     *
     * @param operatorDeptId 迁入方角色所属部门
     * @param operatorScope  迁入方数据范围
     * @param targetDeptId   迁入目标部门
     * @param userId         被迁入用户
     * @param roleId         用户已绑定角色
     * @param competitor     竞争事务
     * @return 迁入方抛出的异常，成功时为 null
     */
    private Throwable runBlockedMoveIn(Long operatorDeptId,
        DataScopeEnum operatorScope,
        Long targetDeptId,
        Long userId,
        Long roleId,
        Runnable competitor) throws Exception {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        CountDownLatch blockerLocked = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<?> blocker =
                executor.submit(() -> transactionTemplate.executeWithoutResult(status -> {
                    jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE id = ? FOR UPDATE",
                        Long.class, userId);
                    blockerLocked.countDown();
                    this.await(releaseBlocker);
                }));
            assertThat(blockerLocked.await(5, TimeUnit.SECONDS)).isTrue();

            UserReq req = this.userReq(userId, targetDeptId, roleId);
            Future<Throwable> moveIn = executor.submit(() -> {
                try {
                    this.withContext(OPERATOR_ID, operatorDeptId, operatorScope,
                        () -> userService.update(req, userId));
                    return null;
                } catch (Throwable e) {
                    return e;
                }
            });
            Awaitility.await()
                .atMost(Duration.ofSeconds(10))
                .until(() -> this.waitingUserLockCount() > 0);

            competitor.run();

            releaseBlocker.countDown();
            blocker.get(5, TimeUnit.SECONDS);
            return moveIn.get(10, TimeUnit.SECONDS);
        } finally {
            releaseBlocker.countDown();
            executor.shutdownNow();
        }
    }

    private int waitingUserLockCount() {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.processlist WHERE ID <> CONNECTION_ID() "
                + "AND INFO LIKE '%sys_user%' AND INFO LIKE '%tenant_id%' "
                + "AND INFO LIKE '%FOR UPDATE%'",
            Integer.class);
        return count == null ? 0 : count;
    }

    private int waitingDeptLockCount() {
        Integer count = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM information_schema.processlist WHERE ID <> CONNECTION_ID() "
                + "AND INFO LIKE '%sys_dept%' AND INFO LIKE '%tenant_id%' "
                + "AND INFO LIKE '%FOR UPDATE%'",
            Integer.class);
        return count == null ? 0 : count;
    }

    private void withContext(Long userId, Long deptId, DataScopeEnum dataScope, Runnable action) {
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(userId);
        UserContext context = new UserContext();
        context.setId(userId);
        context.setUsername(USERNAME_PREFIX + userId);
        context.setDeptId(deptId);
        context.setRoles(Set.of(new RoleContext(1L, "qa_barrier_operator", dataScope)));
        UserContextHolder.setContext(context, false);
        try {
            TenantUtils.execute(DEFAULT_TENANT_ID, action::run);
        } finally {
            UserContextHolder.clearContext();
            StpUtil.logout(userId);
            SaTokenContextMockUtil.clearContext();
        }
    }

    private void runAsSuperAdmin(Runnable action) {
        UserContext context = new UserContext();
        context.setId(OPERATOR_ID);
        context.setUsername("admin");
        context.setDeptId(1L);
        context.setRoles(Set.of(new RoleContext(1L, "super_admin", DataScopeEnum.ALL)));
        UserContextHolder.setContext(context, false);
        try {
            TenantUtils.execute(DEFAULT_TENANT_ID, action::run);
        } finally {
            UserContextHolder.clearContext();
        }
    }

    private void seedMoveInProbe() {
        this.insertDept(MOVE_IN_SOURCE_ID, "qa_barrier_source", 0L, "0",
            DisEnableStatusEnum.ENABLE);
        this.insertDept(MOVE_IN_TARGET_ID, "qa_barrier_target", 0L, "0",
            DisEnableStatusEnum.ENABLE);
        this.insertRole(MOVE_IN_ROLE_ID);
        this.insertUser(MOVE_IN_USER_ID, MOVE_IN_SOURCE_ID);
        jdbcTemplate.update(
            "INSERT INTO sys_user_role (user_id, role_id, tenant_id) VALUES (?, ?, 0)",
            MOVE_IN_USER_ID, MOVE_IN_ROLE_ID);
    }

    private void seedMoveOutProbe() {
        this.insertDept(MOVE_OUT_OWNER_ID, "qa_barrier_owner", 1L, "0,1",
            DisEnableStatusEnum.ENABLE);
        this.insertDept(MOVE_OUT_PARENT_ID, "qa_barrier_parent", MOVE_OUT_OWNER_ID, "0,1,"
            + MOVE_OUT_OWNER_ID, DisEnableStatusEnum.ENABLE);
        this.insertDept(MOVE_OUT_TARGET_ID, "qa_barrier_child", MOVE_OUT_PARENT_ID, "0,1,"
            + MOVE_OUT_OWNER_ID + "," + MOVE_OUT_PARENT_ID, DisEnableStatusEnum.ENABLE);
        this.insertRole(MOVE_OUT_ROLE_ID);
        this.insertUser(MOVE_OUT_USER_ID, MOVE_OUT_OWNER_ID);
        jdbcTemplate.update(
            "INSERT INTO sys_user_role (user_id, role_id, tenant_id) VALUES (?, ?, 0)",
            MOVE_OUT_USER_ID, MOVE_OUT_ROLE_ID);
    }

    private void seedDisableProbe() {
        this.insertDept(DISABLE_SOURCE_ID, "qa_barrier_disable_source", 0L, "0",
            DisEnableStatusEnum.ENABLE);
        this.insertDept(DISABLE_TARGET_ID, "qa_barrier_disable_target", 0L, "0",
            DisEnableStatusEnum.ENABLE);
        this.insertRole(DISABLE_ROLE_ID);
        this.insertUser(DISABLE_USER_ID, DISABLE_SOURCE_ID);
        jdbcTemplate.update(
            "INSERT INTO sys_user_role (user_id, role_id, tenant_id) VALUES (?, ?, 0)",
            DISABLE_USER_ID, DISABLE_ROLE_ID);
    }

    private UserReq userReq(Long userId, Long deptId, Long roleId) {
        UserReq req = new UserReq();
        req.setUsername(this.usernameOf(userId));
        req.setNickname("qa_barrier_user");
        req.setGender(GenderEnum.MALE);
        req.setDeptId(deptId);
        req.setRoleIds(List.of(roleId));
        req.setStatus(DisEnableStatusEnum.ENABLE);
        return req;
    }

    private DeptReq deptReq(String name, Long parentId, DisEnableStatusEnum status) {
        DeptReq req = new DeptReq();
        req.setName(name);
        req.setParentId(parentId);
        req.setStatus(status);
        return req;
    }

    private Long deptIdOf(Long userId) {
        return jdbcTemplate.queryForObject("SELECT dept_id FROM sys_user WHERE id = ?", Long.class,
            userId);
    }

    private String usernameOf(Long userId) {
        return jdbcTemplate.queryForObject("SELECT username FROM sys_user WHERE id = ?",
            String.class,
            userId);
    }

    private void insertDept(Long id,
        String name,
        Long parentId,
        String ancestors,
        DisEnableStatusEnum status) {
        jdbcTemplate.update(
            "INSERT INTO sys_dept (id, name, parent_id, ancestors, sort, status, is_system, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, ?, ?, 999, ?, b'0', 1, NOW(), 0, ?)",
            id, name, parentId, ancestors, status.getValue(), DEFAULT_TENANT_ID);
    }

    private void insertRole(Long id) {
        jdbcTemplate.update(
            "INSERT INTO sys_role (id, name, code, data_scope, sort, is_system, create_user, "
                + "create_time, deleted, tenant_id) "
                + "VALUES (?, ?, ?, 1, 999, b'0', 1, NOW(), 0, ?)",
            id, "qa_role_" + id % 100000, "qa_br_" + id, DEFAULT_TENANT_ID);
    }

    private void insertUser(Long id, Long deptId) {
        jdbcTemplate.update(
            "INSERT INTO sys_user (id, username, nickname, gender, status, is_system, dept_id, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, ?, 1, 1, b'0', ?, 1, NOW(), 0, ?)",
            id, USERNAME_PREFIX + id, "qa_barrier_user", deptId, DEFAULT_TENANT_ID);
    }

    private void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(15, TimeUnit.SECONDS)).as("等待屏障释放超时").isTrue();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

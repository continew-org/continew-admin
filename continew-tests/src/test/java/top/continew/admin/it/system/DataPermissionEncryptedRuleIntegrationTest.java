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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.starter.encrypt.field.util.EncryptHelper;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * 数据权限加密字段与失败关闭集成测试
 *
 * <p>
 * 探针手机号按真实字段加密能力写入库内密文，规则条件保存明文固定值，查询时由
 * {@link top.continew.admin.system.config.DataRuleSqlBuilder} 复用既有加密能力生成密文条件，
 * 与库内密文直接比较后命中目标用户。未登录、登录后缺少用户上下文时，带数据权限的查询必须
 * 直接失败；未标注数据权限的身份读取路径仍可访问。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DataPermissionEncryptedRuleIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long SEEDED_ROOT_DEPT_ID = 1L;
    private static final String SUFFIX = String.valueOf(System.nanoTime() % 1000000000L);
    private static final String SELF_USERNAME = "qa_enc_self_" + SUFFIX;
    private static final String MATCH_USERNAME = "qa_enc_match_" + SUFFIX;
    private static final String OTHER_USERNAME = "qa_enc_other_" + SUFFIX;
    private static final String ROLE_CODE = "qa_enc_" + SUFFIX;
    private static final String RULE_NAME = "qa_enc_rule_" + SUFFIX;
    private static final String SELF_PHONE = "1390000" + SUFFIX;
    private static final String MATCH_PHONE = "1380000" + SUFFIX;
    private static final String OTHER_PHONE = "1370000" + SUFFIX;

    @Autowired
    private UserMapper userMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Long selfUserId;
    private Long matchUserId;
    private Long otherUserId;
    private Long roleId;
    private Long ruleId;
    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUp() {
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        selfUserId = insertUser(SELF_USERNAME, SELF_PHONE);
        matchUserId = insertUser(MATCH_USERNAME, MATCH_PHONE);
        otherUserId = insertUser(OTHER_USERNAME, OTHER_PHONE);
        jdbcTemplate.update("UPDATE sys_user SET create_user = ? WHERE id = ?", selfUserId,
            selfUserId);
        roleId = insertRole();
        jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id, tenant_id) "
            + "VALUES (?, ?, ?)", selfUserId, roleId, DEFAULT_TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        jdbcTemplate.update("DELETE FROM sys_role_data_rule WHERE role_id = ?", roleId);
        if (ruleId != null) {
            jdbcTemplate.update("DELETE FROM sys_data_rule_condition WHERE rule_id = ?", ruleId);
            jdbcTemplate.update("DELETE FROM sys_data_rule WHERE id = ?", ruleId);
        }
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", selfUserId);
        jdbcTemplate.update("DELETE FROM sys_user WHERE id IN (?, ?, ?)", selfUserId, matchUserId,
            otherUserId);
        jdbcTemplate.update("DELETE FROM sys_role WHERE id = ?", roleId);
    }

    @Test
    void shouldStorePhoneAsCiphertextInDatabase() {
        String stored = jdbcTemplate.queryForObject("SELECT phone FROM sys_user WHERE id = ?",
            String.class, matchUserId);

        assertThat(stored).as("库内手机号必须是确定性密文，而非明文").isNotEqualTo(MATCH_PHONE)
            .isEqualTo(EncryptHelper.encrypt(MATCH_PHONE));
    }

    @ParameterizedTest
    @MethodSource("encryptedRuleCases")
    void shouldMatchEncryptedPhoneWithFixedRuleValue(String operator, String value,
        List<String> expectedPhones) {
        ruleId = insertPhoneRule(operator, value);
        loginWithRole(selfUserId);

        AtomicReference<List<UserDO>> usersRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> usersRef.set(userMapper.selectList(null)));

        List<String> phones = usersRef.get().stream().map(UserDO::getPhone).toList();
        assertThat(phones).as("规则按库内密文比较，%s 条件返回全部预期手机号", operator)
            .containsAll(expectedPhones);
        List<String> unexpectedPhones = List.of(SELF_PHONE, MATCH_PHONE, OTHER_PHONE)
            .stream()
            .filter(phone -> !expectedPhones.contains(phone))
            .toList();
        if (!unexpectedPhones.isEmpty()) {
            assertThat(phones).as("%s 条件不得返回条件外手机号", operator)
                .doesNotContainAnyElementsOf(unexpectedPhones);
        }
        assertThat(phones).as("SELF 范围的本人行始终保留").contains(SELF_PHONE);
    }

    private static Stream<Arguments> encryptedRuleCases() {
        return Stream.of(Arguments.of("EQ", MATCH_PHONE, List.of(SELF_PHONE, MATCH_PHONE)),
            Arguments.of("NE", MATCH_PHONE, List.of(SELF_PHONE, OTHER_PHONE)),
            Arguments.of("IN", MATCH_PHONE + "," + OTHER_PHONE,
                List.of(SELF_PHONE, MATCH_PHONE, OTHER_PHONE)),
            Arguments.of("NOT_IN", MATCH_PHONE, List.of(SELF_PHONE, OTHER_PHONE)));
    }

    @Test
    void shouldRejectAnnotatedQueryWithoutLogin() {
        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID,
            () -> userMapper.selectList(null)))
            .hasRootCauseInstanceOf(DataPermissionException.class);
    }

    @Test
    void shouldRejectAnnotatedQueryWhenContextMissingAfterLogin() {
        StpUtil.login(selfUserId);

        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID,
            () -> userMapper.selectList(null)))
            .hasRootCauseInstanceOf(DataPermissionException.class);
    }

    @Test
    void shouldKeepIdentityReadsAvailableWithoutLogin() {
        AtomicReference<UserDO> byIdRef = new AtomicReference<>();
        AtomicReference<UserDO> byUsernameRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> {
            byIdRef.set(userMapper.selectById(selfUserId));
            byUsernameRef.set(userMapper.selectByUsername(SELF_USERNAME));
        });
        assertThat(byIdRef.get()).isNotNull();
        assertThat(byUsernameRef.get()).isNotNull();
    }

    @Test
    void shouldRejectWhenResourceDisabled() {
        loginWithRole(selfUserId);
        Integer originalStatus = jdbcTemplate.queryForObject(
            "SELECT status FROM sys_data_resource WHERE id = 1", Integer.class);
        jdbcTemplate.update("UPDATE sys_data_resource SET status = 2 WHERE id = 1");
        try {
            assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID,
                () -> userMapper.selectList(null)))
                .hasRootCauseInstanceOf(DataPermissionException.class);
        } finally {
            jdbcTemplate.update("UPDATE sys_data_resource SET status = ? WHERE id = 1",
                originalStatus);
        }
    }

    private Long insertUser(String username, String phone) {
        jdbcTemplate.update(
            "INSERT INTO sys_user (username, nickname, gender, status, is_system, dept_id, "
                + "phone, create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, ?, 0, 1, b'0', ?, ?, 1, NOW(), 0, ?)",
            username, "qa_un_" + SUFFIX, SEEDED_ROOT_DEPT_ID, EncryptHelper.encrypt(
                phone),
            DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_user WHERE username = ?", Long.class,
            username);
    }

    private Long insertRole() {
        jdbcTemplate.update(
            "INSERT INTO sys_role (name, code, data_scope, sort, is_system, create_user, "
                + "create_time, deleted, tenant_id) VALUES (?, ?, ?, 999, b'0', 1, NOW(), 0, ?)",
            "qa_rn_" + SUFFIX, ROLE_CODE, DataScopeEnum.SELF.getValue(), DEFAULT_TENANT_ID);
        return jdbcTemplate.queryForObject("SELECT id FROM sys_role WHERE code = ?", Long.class,
            ROLE_CODE);
    }

    private Long insertPhoneRule(String operator, String plaintextPhone) {
        jdbcTemplate.update(
            "INSERT INTO sys_data_rule (resource_id, name, description, status, sort, "
                + "create_user, create_time, deleted, tenant_id) "
                + "VALUES (1, ?, NULL, 1, 1, 1, NOW(), 0, ?)",
            RULE_NAME, DEFAULT_TENANT_ID);
        Long id = jdbcTemplate.queryForObject("SELECT id FROM sys_data_rule WHERE name = ?",
            Long.class, RULE_NAME);
        jdbcTemplate.update(
            "INSERT INTO sys_data_rule_condition (rule_id, field_key, operator, value_type, "
                + "value_source, value, logic, sort, create_user, create_time, deleted, tenant_id) "
                + "VALUES (?, 'phone', ?, 'STRING', 'FIXED', ?, 'AND', 1, 1, NOW(), 0, ?)",
            id, operator, plaintextPhone, DEFAULT_TENANT_ID);
        jdbcTemplate.update("INSERT INTO sys_role_data_rule (role_id, rule_id, create_user, "
            + "create_time, deleted, tenant_id) VALUES (?, ?, 1, NOW(), 0, ?)", roleId, id,
            DEFAULT_TENANT_ID);
        return id;
    }

    private void loginWithRole(Long userId) {
        StpUtil.login(userId);
        UserContext context = new UserContext();
        context.setId(userId);
        context.setUsername(SELF_USERNAME);
        context.setDeptId(SEEDED_ROOT_DEPT_ID);
        context.setTenantId(DEFAULT_TENANT_ID);
        context.setRoles(Set.of(new RoleContext(roleId, ROLE_CODE, DataScopeEnum.SELF)));
        UserContextHolder.setContext(context, false);
    }
}

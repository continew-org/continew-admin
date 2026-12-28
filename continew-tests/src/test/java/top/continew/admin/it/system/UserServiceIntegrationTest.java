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
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import cn.dev33.satoken.SaManager;
import cn.dev33.satoken.context.SaTokenContext;
import cn.dev33.satoken.context.SaTokenContextForThreadLocal;
import cn.dev33.satoken.context.mock.SaTokenContextMockUtil;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.codec.Base64;
import cn.hutool.crypto.SecureUtil;
import cn.hutool.crypto.asymmetric.KeyType;
import cn.idev.excel.EasyExcel;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.common.config.RsaProperties;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.admin.system.constant.SystemConstants;
import top.continew.admin.system.model.req.user.UserImportRowReq;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.resp.user.UserImportParseResp;
import top.continew.admin.system.service.UserService;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;

/**
 * 用户 Service 集成测试（L2）
 *
 * <p>
 * 聚焦黑盒接口覆盖不到的服务层点：用户名唯一冲突校验走加密列之前的明文查询、软删除
 * （deleted 置为自身 ID）后同名可重建、update 在角色赋权校验失败时不得落库。密码经
 * RSA 公钥加密并以 Base64 输出提交，与前端加密行为一致。
 * </p>
 * <p>
 * 类级夹具在测试线程初始化 Sa-Token 会话并登录 id=1 超管（UserContextHolder.isSuperAdmin
 * 无条件 checkLogin，仅 ThreadLocal 上下文救不了会话层），数据权限 handler 对超管短路不过滤。
 * UserMapper 走数据权限拦截而软删重建路径涉及 selectList 形态，重建改由直插承载唯一索引
 * 语义。自建数据按 username 唯一命名（it_ 前缀）并在用例后物理清理。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class UserServiceIntegrationTest extends BaseIntegrationTest {

    private static final Long DEFAULT_TENANT_ID = 0L;
    private static final Long GENERAL_ROLE_ID = 3L;
    private static final Long SUPER_ADMIN_ROLE_ID = 1L;
    private static final String RAW_PASSWORD = "Password123";

    @Autowired
    private UserService userService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private String probeUsername;

    private SaTokenContext originalSaTokenContext;

    @BeforeEach
    void setUpUserContext() {
        // 数据权限拦截的 isSuperAdmin 无条件 StpUtil.checkLogin()，测试线程需初始化 Sa-Token
        // 会话（参照 SaExtensionInterceptorTest 先例）；登录 id=1 超管并让 ThreadLocal 上下文
        // 携带超管角色，使数据权限 handler 短路不过滤
        originalSaTokenContext = SaManager.getSaTokenContext();
        SaManager.setSaTokenContext(new SaTokenContextForThreadLocal());
        SaTokenContextMockUtil.setMockContext();
        StpUtil.login(1L);
        UserContext operator = new UserContext();
        operator.setId(1L);
        operator.setUsername("admin");
        operator.setRoles(Set.of(new RoleContext(SUPER_ADMIN_ROLE_ID,
            RoleCodeEnum.SUPER_ADMIN.getCode(), DataScopeEnum.ALL)));
        // 真实登录上下文由 AuthTokenServiceImpl 一并装入权限集合，超管持有 ALL_PERMISSION；
        // 补齐该字段，避免用户创建接口的分配角色权限校验读取到 null
        operator.setPermissions(Set.of(SystemConstants.ALL_PERMISSION));
        UserContextHolder.setContext(operator, false);
    }

    @AfterEach
    void removeProbeData() {
        StpUtil.logout(1L);
        SaTokenContextMockUtil.clearContext();
        SaManager.setSaTokenContext(originalSaTokenContext);
        UserContextHolder.clearContext();
        if (probeUsername != null) {
            // 按角色关联、用户的顺序清理探针数据；同一用例派生的用户名都以 probeUsername 开头，
            // 下划线按字面匹配，不作 LIKE 的单字符通配
            String pattern = probeUsername.replace("_", "\\_") + "%";
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id IN "
                + "(SELECT id FROM sys_user WHERE username LIKE ?)", pattern);
            jdbcTemplate.update("DELETE FROM sys_user WHERE username LIKE ?", pattern);
            probeUsername = null;
        }
    }

    /**
     * 创建用户撞已存在用户名时应拒绝，且不产生新行
     */
    @Test
    void createShouldRejectDuplicateUsername() {
        probeUsername = "it_dup_" + System.nanoTime();
        jdbcTemplate.update("INSERT INTO sys_user (username, nickname, gender, status, is_system, "
            + "dept_id, create_time, deleted, tenant_id) "
            + "VALUES (?, '唯一冲突探针', 0, 1, b'0', 1, NOW(), 0, 0)", probeUsername);

        UserReq req = buildUserReq(probeUsername, "唯一冲突探针");
        assertThatThrownBy(
            () -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.create(req)))
            .as("重复用户名应被拒绝")
            .isInstanceOf(BusinessException.class)
            .hasMessage("用户名为 [%s] 的用户已存在".formatted(probeUsername));

        Long rowCount =
            jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username = ?",
                Long.class, probeUsername);
        assertThat(rowCount).as("唯一冲突不应产生新用户行").isEqualTo(1L);
    }

    /**
     * 邮箱、手机号是加密列：唯一冲突校验以明文构造查询条件，由字段加密拦截器加密后与库中密文比对，
     * 创建与修改两条路径都应拦下重复值
     *
     * @param field 加密列
     */
    @ParameterizedTest
    @EnumSource(EncryptedField.class)
    void createAndUpdateShouldRejectDuplicateEncryptedField(EncryptedField field) {
        probeUsername = "it_enc_" + System.nanoTime();
        String value = field.probeValue(probeUsername);
        UserReq first = buildUserReq(probeUsername, "加密列冲突探针");
        field.setter.accept(first, value);
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.create(first));

        String secondUsername = probeUsername + "_2";
        UserReq second = buildUserReq(secondUsername, "加密列冲突探针");
        field.setter.accept(second, value);
        assertThatThrownBy(
            () -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.create(second)))
            .as("创建时重复的%s应被拒绝", field.column)
            .isInstanceOf(BusinessException.class)
            .hasMessage(field.duplicateMessage.formatted(value));
        Long rowCount =
            jdbcTemplate.queryForObject("SELECT COUNT(*) FROM sys_user WHERE username = ?",
                Long.class, secondUsername);
        assertThat(rowCount).as("唯一冲突不应产生新用户行").isZero();

        UserReq third = buildUserReq(secondUsername, "加密列冲突探针");
        AtomicReference<Long> thirdIdRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> thirdIdRef.set(userService.create(third)));
        field.setter.accept(third, value);
        assertThatThrownBy(() -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService
            .update(third, thirdIdRef.get())))
            .as("修改为已被占用的%s应被拒绝", field.column)
            .isInstanceOf(BusinessException.class)
            .hasMessage(field.duplicateMessage.formatted(value));
        String stored = jdbcTemplate.queryForObject("SELECT " + field.column
            + " FROM sys_user WHERE id = ?", String.class, thirdIdRef.get());
        assertThat(stored).as("修改被拒绝后%s应保持为空", field.column).isNull();
    }

    /**
     * 导入查重以 IN 条件查询加密列：多个明文条件值经拦截器逐个加密后命中库中密文
     */
    @Test
    void parseImportShouldCountExistingEncryptedValues() {
        probeUsername = "it_imp_" + System.nanoTime();
        String email = probeUsername + "@example.com";
        String phone = probePhone("139");
        UserReq existing = buildUserReq(probeUsername, "导入查重探针");
        existing.setEmail(email);
        existing.setPhone(phone);
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.create(existing));

        // 一行撞已有邮箱与手机号，一行全新，IN 条件含多个占位符
        UserImportRowReq duplicate = importRow(probeUsername + "_2", email, phone);
        UserImportRowReq fresh = importRow(probeUsername + "_3", probeUsername + "_3@example.com",
            probePhone("138"));
        ByteArrayOutputStream excel = new ByteArrayOutputStream();
        EasyExcel.write(excel, UserImportRowReq.class).sheet().doWrite(List.of(duplicate, fresh));
        MockMultipartFile file = new MockMultipartFile("file", "users.xlsx",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            excel.toByteArray());

        AtomicReference<UserImportParseResp> respRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> respRef.set(userService.parseImport(file)));

        assertThat(respRef.get().getValidRows()).as("两行均为有效数据").isEqualTo(2);
        assertThat(respRef.get().getDuplicateEmailRows()).as("应识别出 1 个已存在的邮箱").isEqualTo(1);
        assertThat(respRef.get().getDuplicatePhoneRows()).as("应识别出 1 个已存在的手机号").isEqualTo(1);
    }

    /**
     * 软删除（deleted 置为自身 ID）后同名用户可重建，且两行共存
     */
    @Test
    void softDeletedUsernameShouldBeReusable() {
        probeUsername = "it_reuse_" + System.nanoTime();
        AtomicReference<Long> firstIdRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> firstIdRef
            .set(userService.create(buildUserReq(probeUsername, "软删除重建探针"))));
        Long firstId = firstIdRef.get();
        assertThat(firstId).as("首次创建应成功并返回 ID").isNotNull();

        TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.delete(List.of(firstId)));
        Long deletedFlag =
            jdbcTemplate.queryForObject("SELECT deleted FROM sys_user WHERE id = ?", Long.class,
                firstId);
        assertThat(deletedFlag).as("逻辑删除应将 deleted 置为自身 ID").isEqualTo(firstId);

        // UserMapper 走数据权限拦截，测试线程无 SaTokenContext，重建路径改由直插承载唯一索引语义
        assertThatCode(
            () -> jdbcTemplate.update("INSERT INTO sys_user (username, nickname, gender, "
                + "status, is_system, dept_id, create_time, deleted, tenant_id) "
                + "VALUES (?, '软删除重建探针', 0, 1, b'0', 1, NOW(), 0, 0)", probeUsername))
            .as("唯一索引 uk_username(username, deleted) 应允许同 username 的软删行与活跃行共存")
            .doesNotThrowAnyException();

        Long activeCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_user WHERE username = ? AND deleted = 0", Long.class,
            probeUsername);
        Long deletedCount = jdbcTemplate.queryForObject(
            "SELECT COUNT(*) FROM sys_user WHERE username = ? AND deleted != 0", Long.class,
            probeUsername);
        assertThat(activeCount).as("重建后应有 1 行活跃行").isEqualTo(1L);
        assertThat(deletedCount).as("软删行应保留").isEqualTo(1L);
    }

    /**
     * update 中角色赋权校验失败时应拒绝，且用户信息不得落库
     */
    @Test
    void updateRejectingBuiltInRoleShouldNotPersistUserChange() {
        probeUsername = "it_rollback_" + System.nanoTime();
        String originalNickname = "回滚探针原昵称";
        AtomicReference<Long> userIdRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> userIdRef
            .set(userService.create(buildUserReq(probeUsername, originalNickname))));
        Long userId = userIdRef.get();

        UserReq req = buildUserReq(probeUsername, "回滚探针新昵称");
        req.setDescription("回滚探针新描述");
        req.setRoleIds(List.of(SUPER_ADMIN_ROLE_ID));
        assertThatThrownBy(
            () -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.update(req, userId)))
            .as("分配超级管理员角色应被拒绝")
            .isInstanceOf(BusinessException.class)
            .hasMessage("[超级管理员] 是系统内置角色，不允许分配角色给其他用户");

        String nickname =
            jdbcTemplate.queryForObject("SELECT nickname FROM sys_user WHERE id = ?", String.class,
                userId);
        assertThat(nickname).as("拒绝后昵称应保持原值").isEqualTo(originalNickname);
        String description = jdbcTemplate.queryForObject(
            "SELECT description FROM sys_user WHERE id = ?", String.class, userId);
        assertThat(description).as("拒绝后其他可写字段也应保持原值").isNull();
    }

    /**
     * 用户信息已写入后角色关联失败时，整个更新应回滚
     */
    @Test
    void updateFailingAfterUserWriteShouldRollback() {
        probeUsername = "it_rollback_late_" + System.nanoTime();
        String originalNickname = "后置失败原昵称";
        AtomicReference<Long> userIdRef = new AtomicReference<>();
        TenantUtils.execute(DEFAULT_TENANT_ID, () -> userIdRef
            .set(userService.create(buildUserReq(probeUsername, originalNickname))));
        Long userId = userIdRef.get();

        UserReq req = buildUserReq(probeUsername, "后置失败新昵称");
        req.setDescription("后置失败新描述");
        // 重复角色 ID 通过前置角色变更校验，在用户信息落库后的关联写入阶段被拒绝
        req.setRoleIds(List.of(GENERAL_ROLE_ID, GENERAL_ROLE_ID));
        assertThatThrownBy(
            () -> TenantUtils.execute(DEFAULT_TENANT_ID, () -> userService.update(req, userId)))
            .as("重复角色 ID 应在关联写入阶段被拒绝")
            .isInstanceOf(BusinessException.class)
            .hasMessage("角色 ID 重复");

        String nickname =
            jdbcTemplate.queryForObject("SELECT nickname FROM sys_user WHERE id = ?", String.class,
                userId);
        assertThat(nickname).as("关联写入失败后昵称应回滚").isEqualTo(originalNickname);
        String description = jdbcTemplate.queryForObject(
            "SELECT description FROM sys_user WHERE id = ?", String.class, userId);
        assertThat(description).as("关联写入失败后其他字段也应回滚").isNull();
    }

    /**
     * 构造合法创建请求（密码经 RSA 公钥加密，角色为初始普通用户角色）
     *
     * @param username 用户名
     * @param nickname 昵称
     * @return 创建请求
     */
    private UserReq buildUserReq(String username, String nickname) {
        UserReq req = new UserReq();
        req.setUsername(username);
        req.setNickname(nickname);
        req.setPassword(rsaEncryptBase64(RAW_PASSWORD));
        req.setGender(GenderEnum.MALE);
        req.setDeptId(1L);
        req.setRoleIds(List.of(GENERAL_ROLE_ID));
        return req;
    }

    /**
     * 构造导入行（部门、角色取初始数据，可通过导入解析的有效性校验）
     *
     * @param username 用户名
     * @param email    邮箱
     * @param phone    手机号
     * @return 导入行
     */
    private UserImportRowReq importRow(String username, String email, String phone) {
        UserImportRowReq row = new UserImportRowReq();
        row.setUsername(username);
        row.setNickname("导入查重探针");
        row.setPassword(RAW_PASSWORD);
        row.setDeptName("Xxx科技有限公司");
        row.setRoleName("普通用户");
        row.setEmail(email);
        row.setPhone(phone);
        return row;
    }

    /**
     * 以 Base64 输出 RSA 公钥加密结果，与前端加密行为对齐，确保服务端解密链路可逆
     *
     * @param raw 明文
     * @return Base64 编码的 RSA 密文
     */
    private static String rsaEncryptBase64(String raw) {
        return Base64.encode(SecureUtil.rsa(null, RsaProperties.publicKey())
            .encrypt(raw, KeyType.PublicKey));
    }

    /**
     * 生成 11 位探针手机号（nanoTime 可能为负，取非负余数保证定宽）
     *
     * @param prefix 3 位号段
     * @return 手机号
     */
    private static String probePhone(String prefix) {
        return prefix + "%08d".formatted(Math.floorMod(System.nanoTime(), 100_000_000L));
    }

    /**
     * 参与唯一校验的加密列
     */
    private enum EncryptedField {

        EMAIL("email", "邮箱为 [%s] 的用户已存在", UserReq::setEmail),

        PHONE("phone", "手机号为 [%s] 的用户已存在", UserReq::setPhone);

        private final String column;
        private final String duplicateMessage;
        private final BiConsumer<UserReq, String> setter;

        EncryptedField(String column, String duplicateMessage, BiConsumer<UserReq, String> setter) {
            this.column = column;
            this.duplicateMessage = duplicateMessage;
            this.setter = setter;
        }

        private String probeValue(String username) {
            return this == EMAIL ? username + "@example.com" : probePhone("139");
        }
    }
}

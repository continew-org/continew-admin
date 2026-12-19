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

package top.continew.admin.api;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import lombok.extern.slf4j.Slf4j;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import top.continew.admin.api.support.L3FixtureSupport;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * 文件管理、回收站与上传会话数据边界 API 测试（L3）
 *
 * <p>
 * 覆盖文件管理功能权限矩阵与公共上传例外、跨租户文件/回收站/统计/查重/目录大小隔离、
 * 同租户上传进度与分片会话归属，以及拒绝请求后数据库与 Redis 状态无副作用（不探测物理存储）。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Tag("api")
class FileDataBoundaryApiTest extends L3FixtureSupport {

    private static final String FILE_PATH = "/system/file";
    private static final String FILE_UPLOAD_PATH = FILE_PATH + "/upload";
    private static final String FILE_DIR_PATH = FILE_PATH + "/dir";
    private static final String FILE_CHECK_PATH = FILE_PATH + "/check";
    private static final String FILE_STATISTICS_PATH = FILE_PATH + "/statistics";
    private static final String FILE_UPLOAD_CONFIG_PATH = FILE_UPLOAD_PATH + "/config/default";
    private static final String FILE_PROGRESS_PATH = FILE_UPLOAD_PATH + "/progress/";
    private static final String FILE_RECYCLE_PATH = FILE_PATH + "/recycle";
    private static final String COMMON_UPLOAD_PATH = "/system/common/file";
    private static final String MULTIPART_PATH = "/system/multipart-upload";

    /**
     * 文件管理种子菜单 ID（1110 目录及 1111-1122 功能按钮），不含 system:file:check。
     */
    private static final List<Long> FILE_MENU_IDS = List.of(1110L, 1111L, 1112L, 1113L,
        1114L, 1115L, 1116L, 1117L, 1118L, 1119L, 1120L, 1121L, 1122L);

    private static final String REDIS_CONTAINER = config("api.redis-container",
        "API_REDIS_CONTAINER", "continew-admin-test-redis-test-1");

    @Test
    @SuppressWarnings("java:S5961")
    void permissionMatrixAndCommonUploadBoundary() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp);
        String noPermUsername = "qa_fdb_perm_" + suffix;
        String noPermPassword = "QaFdb1" + suffix;
        String fileUsername = "qa_fdb_fm_" + suffix;
        String filePassword = "QaFdb2" + suffix;
        Long noPermRoleId = null;
        Long noPermUserId = null;
        Long fileRoleId = null;
        Long fileUserId = null;
        Long adminUserId = null;
        String adminUploadId = null;
        List<Long> createdFileIds = new ArrayList<>();
        List<String> createdTaskIds = new ArrayList<>();
        List<String> createdUploadIds = new ArrayList<>();
        try {
            useTenant(DEFAULT_TENANT_ID);
            String adminToken = loginAsDefaultAdmin();
            adminUserId = userInfo(adminToken, DEFAULT_TENANT_ID).jsonPath()
                .getLong("data.id");
            Assertions.assertNotNull(adminUserId, "平台超管 user/info 应返回用户 ID");

            byte[] targetContent = bytes("target-content-" + suffix);
            String targetName = "target_" + suffix + ".txt";
            String adminTaskId = "qa_fdb_admin_task_" + suffix;
            createdTaskIds.add(adminTaskId);
            long targetFileId = uploadFileId(adminToken, DEFAULT_TENANT_ID, targetName,
                targetContent, "/", adminTaskId);
            createdFileIds.add(targetFileId);
            final String targetSha = sha256Hex(targetContent);

            String adminDirName = "dir_" + suffix;
            long adminDirId = createDirOk(adminToken, DEFAULT_TENANT_ID, adminDirName, "/");
            createdFileIds.add(adminDirId);

            String recycleName = "recycle_" + suffix + ".txt";
            long recycleFileId = uploadFileId(adminToken, DEFAULT_TENANT_ID, recycleName, bytes(
                "recycle-content-" + suffix), "/", null);
            createdFileIds.add(recycleFileId);
            assertBizOk(deleteFilesRaw(adminToken, DEFAULT_TENANT_ID, List
                .of(recycleFileId)));
            Assertions.assertEquals(1L, deletedValue(recycleFileId), "预置回收站记录应处于已删除状态");

            byte[] adminMpContent = bytes("admin-multipart-" + suffix);
            String adminMpName = "admin_mp_" + suffix + ".txt";
            Response adminInit = initMultipartRequest(asToken(adminToken, DEFAULT_TENANT_ID),
                adminMpName, adminMpContent.length, md5Hex(adminMpContent), "/");
            assertBizOk(adminInit);
            adminUploadId = uploadIdOf(adminInit);
            createdUploadIds.add(adminUploadId);

            noPermRoleId = createRole("QA-FDB-NP-" + suffix, "qa_fdb_np_" + suffix);
            noPermUserId = createUser(noPermUsername, "qa_fdb_np_" + suffix, noPermPassword, List
                .of(noPermRoleId));
            fileRoleId = createRole("QA-FDB-FM-" + suffix, "qa_fdb_fm_" + suffix);
            updateRolePermission(fileRoleId, FILE_MENU_IDS);
            fileUserId = createUser(fileUsername, "qa_fdb_fm_" + suffix, filePassword, List
                .of(fileRoleId));

            useTenant(DEFAULT_TENANT_ID);
            String noPermToken = login(noPermUsername, noPermPassword);
            Assertions.assertFalse(permissionsOf(userInfo(noPermToken, DEFAULT_TENANT_ID))
                .contains("system:file:list"), "无权限用户不应持有文件列表权限");
            useTenant(DEFAULT_TENANT_ID);
            String fileToken = login(fileUsername, filePassword);
            List<String> filePermissions = permissionsOf(userInfo(fileToken, DEFAULT_TENANT_ID));
            Assertions.assertTrue(filePermissions.contains("system:file:list"),
                "文件角色权限快照应含 system:file:list，实际 " + filePermissions);
            Assertions.assertTrue(filePermissions.contains("system:file:upload"),
                "文件角色权限快照应含 system:file:upload，实际 " + filePermissions);
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();

            final int fileCountBefore = queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0");
            Map<String, String> progressBefore = redisSnapshot(
                "file:upload:progress:*:" + adminTaskId);
            Assertions.assertFalse(progressBefore.isEmpty(), "上传任务应写入进度键");
            Map<String, String> multipartBefore = redisSnapshot("multipart:*" + adminUploadId
                + "*");
            Assertions.assertFalse(multipartBefore.isEmpty(), "分片初始化应写入会话键");

            assertForbidden(pageRaw(noPermToken, DEFAULT_TENANT_ID, targetName), "无权限分页查询");
            assertForbidden(statisticsRaw(noPermToken, DEFAULT_TENANT_ID), "无权限文件统计");
            assertForbidden(uploadConfigRaw(noPermToken, DEFAULT_TENANT_ID), "无权限上传配置");
            assertForbidden(progressRaw(noPermToken, DEFAULT_TENANT_ID, adminTaskId),
                "无权限上传进度");
            assertForbidden(checkRaw(noPermToken, DEFAULT_TENANT_ID, targetSha), "无权限查重");
            assertForbidden(uploadFileRequest(asToken(noPermToken, DEFAULT_TENANT_ID),
                "denied_" + suffix + ".txt", bytes("denied"), "/", null), "无权限上传");
            assertForbidden(createDirRaw(asToken(noPermToken, DEFAULT_TENANT_ID), "denied_dir_"
                + suffix, "/"), "无权限建目录");
            assertForbidden(calcDirSizeRaw(noPermToken, DEFAULT_TENANT_ID, adminDirId),
                "无权限计算目录大小");
            assertForbidden(updateFileRequest(asToken(noPermToken, DEFAULT_TENANT_ID),
                targetFileId, "hijack_" + suffix + ".txt", "/"), "无权限修改");
            assertForbidden(deleteFilesRaw(noPermToken, DEFAULT_TENANT_ID, List
                .of(targetFileId)), "无权限批量删除");
            assertForbidden(recyclePageRaw(noPermToken, DEFAULT_TENANT_ID, null), "无权限回收站分页");
            assertForbidden(recycleRestoreRaw(noPermToken, DEFAULT_TENANT_ID, recycleFileId),
                "无权限回收站还原");
            assertForbidden(recycleDeleteRaw(noPermToken, DEFAULT_TENANT_ID, recycleFileId),
                "无权限回收站彻底删除");
            assertForbidden(recycleCleanRaw(noPermToken, DEFAULT_TENANT_ID), "无权限清空回收站");
            assertForbidden(initMultipartRequest(asToken(noPermToken, DEFAULT_TENANT_ID),
                "denied_mp_" + suffix + ".txt", bytes("denied-mp").length, md5Hex(bytes(
                    "denied-mp")),
                "/"), "无权限分片初始化");
            assertForbidden(uploadPartRaw(noPermToken, DEFAULT_TENANT_ID, adminUploadId, 1,
                adminMpContent, "/"), "无权限上传分片");
            assertForbidden(completeRaw(noPermToken, DEFAULT_TENANT_ID, adminUploadId),
                "无权限完成分片");
            assertForbidden(cancelRaw(noPermToken, DEFAULT_TENANT_ID, adminUploadId),
                "无权限取消分片");

            Assertions.assertEquals(fileCountBefore, queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0"), "越权请求不得新增文件记录");
            Assertions.assertEquals(0L, deletedValue(targetFileId), "越权修改/删除不得改变目标文件状态");
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + targetFileId + " AND original_name = '" + targetName + "' AND deleted = 0"),
                "越权修改不得改变目标文件名称");
            Assertions.assertEquals(1L, deletedValue(recycleFileId), "越权回收站操作不得影响既有回收记录");
            Assertions.assertEquals(progressBefore, redisSnapshot("file:upload:progress:*:"
                + adminTaskId), "越权请求不得改写他人上传进度");
            Assertions.assertEquals(multipartBefore, redisSnapshot("multipart:*" + adminUploadId
                + "*"), "越权请求不得改写他人分片会话");

            byte[] commonContent = bytes("common-" + suffix);
            Response commonResp = commonUploadRequest(asToken(noPermToken, DEFAULT_TENANT_ID),
                "common_" + suffix + ".txt", commonContent, "/");
            assertBizOk(commonResp);
            long commonFileId = extractId(commonResp, "公共上传");
            createdFileIds.add(commonFileId);
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + commonFileId + " AND tenant_id = 0 AND deleted = 0"),
                "公共上传应落库到当前租户文件空间");

            Response anonCommon = commonUploadRequest(given().header("X-Tenant-Id", "0"),
                "anon_common_" + suffix + ".txt", bytes("anon-common"), "/");
            assertUnauthorized(anonCommon, "匿名公共上传");

            byte[] permContent = bytes("perm-" + suffix);
            String permTaskId = "qa_fdb_perm_task_" + suffix;
            createdTaskIds.add(permTaskId);
            long permFileId = uploadFileId(fileToken, DEFAULT_TENANT_ID, "perm_" + suffix + ".txt",
                permContent, "/", permTaskId);
            createdFileIds.add(permFileId);
            Response progress = progressRaw(fileToken, DEFAULT_TENANT_ID, permTaskId);
            assertBizOk(progress);
            Assertions.assertEquals("COMPLETED", progress.jsonPath().getString("data.status"),
                "上传完成后进度状态应为 COMPLETED");
            Assertions.assertEquals(String.valueOf(permFileId), progress.jsonPath()
                .getString("data.fileId"), "上传进度应指向本人上传的文件");
            Assertions.assertEquals(100, progress.jsonPath().getInt("data.percentage"),
                "上传完成后进度应为 100");

            Response page = pageRaw(fileToken, DEFAULT_TENANT_ID, "perm_" + suffix + ".txt");
            assertBizOk(page);
            Assertions.assertTrue(pageIds(page).contains(permFileId), "文件角色分页应能看到本人上传的文件");
            Response stats = statisticsRaw(fileToken, DEFAULT_TENANT_ID);
            assertBizOk(stats);
            Assertions.assertTrue(extractLong(stats, "data.number", "文件统计") >= 1,
                "文件角色统计应包含当前文件");
            assertBizOk(uploadConfigRaw(fileToken, DEFAULT_TENANT_ID));

            Response adminCheck = checkRaw(adminToken, DEFAULT_TENANT_ID, targetSha);
            assertBizOk(adminCheck);
            Assertions.assertEquals(targetFileId, extractId(adminCheck, "平台超管查重"),
                "平台超管查重应命中本租户文件");
            // 种子菜单未提供 system:file:check，普通文件角色无法被授予查重权限，此处确认拒绝边界
            Response fileCheck = checkRaw(fileToken, DEFAULT_TENANT_ID, targetSha);
            assertForbidden(fileCheck, "普通文件角色无查重权限");
            log.warn("文件查重权限种子缺口：system:file:check 未在 sys_menu 种子数据中提供，"
                + "普通文件角色调用 GET /system/file/check 按无权限拒绝");

            String permDirName = "pdir_" + suffix;
            long permDirId = createDirOk(fileToken, DEFAULT_TENANT_ID, permDirName, "/");
            createdFileIds.add(permDirId);
            byte[] childContent = bytes("child-" + suffix);
            long childId = uploadFileId(fileToken, DEFAULT_TENANT_ID, "child_" + suffix + ".txt",
                childContent, "/" + permDirName, null);
            createdFileIds.add(childId);
            Response dirSize = calcDirSizeRaw(fileToken, DEFAULT_TENANT_ID, permDirId);
            assertBizOk(dirSize);
            Assertions.assertEquals(childContent.length, extractLong(dirSize, "data.size", "目录大小"),
                "目录大小应统计当前租户下拉子项大小");
            String renamed = "renamed_" + suffix + ".txt";
            assertBizOk(updateFileRequest(asToken(fileToken, DEFAULT_TENANT_ID), childId, renamed,
                "/" + permDirName));
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + childId + " AND original_name = '" + renamed + "' AND parent_path = '/"
                + permDirName + "' AND deleted = 0"), "文件重命名应仅更新名称不改动目录");

            String recName = "precycle_" + suffix + ".txt";
            long recId = uploadFileId(fileToken, DEFAULT_TENANT_ID, recName, bytes(
                "precycle-" + suffix), "/", null);
            createdFileIds.add(recId);
            assertBizOk(deleteFilesRaw(fileToken, DEFAULT_TENANT_ID, List.of(recId)));
            Assertions.assertEquals(1L, deletedValue(recId), "文件删除后应进入回收站");
            Response recPage = recyclePageRaw(fileToken, DEFAULT_TENANT_ID, recName);
            assertBizOk(recPage);
            Assertions.assertTrue(pageIds(recPage).contains(recId), "回收站分页应包含本人删除的文件");
            assertBizOk(recycleRestoreRaw(fileToken, DEFAULT_TENANT_ID, recId));
            Assertions.assertEquals(0L, deletedValue(recId), "回收站还原后文件应恢复有效状态");
            assertBizOk(deleteFilesRaw(fileToken, DEFAULT_TENANT_ID, List.of(recId)));
            assertBizOk(recycleDeleteRaw(fileToken, DEFAULT_TENANT_ID, recId));
            Assertions.assertEquals(recId, deletedValue(recId), "回收站彻底删除后逻辑删除值应等于记录 ID");

            byte[] mpContent = bytes("perm-multipart-" + suffix);
            String mpName = "mp_" + suffix + ".txt";
            Response initResp = initMultipartRequest(asToken(fileToken, DEFAULT_TENANT_ID), mpName,
                mpContent.length, md5Hex(mpContent), "/");
            assertBizOk(initResp);
            String uploadId = uploadIdOf(initResp);
            createdUploadIds.add(uploadId);
            String mpPartPath = initResp.jsonPath().getString("data.path");
            Response partResp = uploadPartRaw(fileToken, DEFAULT_TENANT_ID, uploadId, 1,
                mpContent, mpPartPath == null ? "/" : mpPartPath);
            assertBizOk(partResp);
            Assertions.assertTrue(partResp.jsonPath().getBoolean("data.success"),
                "本人上传分片应成功");
            Response completeResp = completeRaw(fileToken, DEFAULT_TENANT_ID, uploadId);
            assertBizOk(completeResp);
            long mpFileId = extractId(completeResp, "完成分片");
            createdFileIds.add(mpFileId);
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + mpFileId + " AND tenant_id = 0 AND deleted = 0"),
                "分片完成应落库到当前租户");

            byte[] cancelContent = bytes("perm-multipart-cancel-" + suffix);
            Response cancelInit = initMultipartRequest(asToken(fileToken, DEFAULT_TENANT_ID),
                "mp_cancel_" + suffix + ".txt", cancelContent.length, md5Hex(cancelContent), "/");
            assertBizOk(cancelInit);
            String cancelUploadId = uploadIdOf(cancelInit);
            createdUploadIds.add(cancelUploadId);
            assertBizOk(cancelRaw(fileToken, DEFAULT_TENANT_ID, cancelUploadId));
            Assertions.assertTrue(redisSnapshot("multipart:*" + cancelUploadId + "*")
                .isEmpty(), "取消分片后应清理本人分片会话");
        } finally {
            cleanupPlatformSide();
            String cleanupToken = getAccessToken();
            if (cleanupToken != null) {
                cleanupFilesQuietly(cleanupToken, DEFAULT_TENANT_ID, createdFileIds);
            }
            for (String taskId : createdTaskIds) {
                if (taskId != null) {
                    deleteRedisQuietly("file:upload:progress:*:" + taskId);
                }
            }
            for (String uploadId : createdUploadIds) {
                if (uploadId != null) {
                    deleteRedisQuietly("multipart:*" + uploadId + "*");
                }
            }
            cleanupMultipartMappingsQuietly(DEFAULT_TENANT_ID, adminUserId);
            cleanupMultipartMappingsQuietly(DEFAULT_TENANT_ID, fileUserId);
            cleanupUsersAndRolesQuietly(nonNullIds(noPermUserId, fileUserId), nonNullIds(
                noPermRoleId, fileRoleId));
        }
    }

    @Test
    @SuppressWarnings("java:S5961")
    void tenantBoundaryAndBatchRecycleStatsCheck() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp);
        long checkMenuId = 880000000L + timestamp % 100000000L;
        String checkMenuTitle = "qa_fdb_check_" + suffix;
        String packageName = "QA-FDB-PKG-" + suffix;
        String tenantName = "qa_fdb_t_" + suffix;
        String domain = "qa-fdb-" + suffix + ".test.local";
        String tenantAdminUsername = "qa_fdb_ta_" + suffix;
        String tenantAdminPassword = "QaFdb3" + suffix;
        Long packageId = null;
        Long tenantId = null;
        String tenantToken = null;
        List<Long> createdAIds = new ArrayList<>();
        List<Long> createdBIds = new ArrayList<>();
        boolean menuInserted = false;
        try {
            useTenant(DEFAULT_TENANT_ID);
            final String adminToken = loginAsDefaultAdmin();
            execMysql("INSERT INTO sys_menu (id, title, parent_id, type, permission, sort, status, "
                + "create_user, create_time) VALUES (" + checkMenuId + ", '" + checkMenuTitle
                + "', 1110, 3, 'system:file:check', 99, 1, 1, NOW())");
            menuInserted = true;
            Set<Long> packageMenuIds = new LinkedHashSet<>(FILE_MENU_IDS);
            packageMenuIds.add(checkMenuId);
            packageId = createPackageWithMenus(packageName, packageMenuIds);
            tenantId = createTenant(tenantName, domain, packageId, tenantAdminUsername,
                tenantAdminPassword);

            useTenant(tenantId);
            tenantToken = login(tenantAdminUsername, tenantAdminPassword);
            List<String> tenantPermissions = permissionsOf(userInfo(tenantToken, tenantId));
            Assertions.assertTrue(tenantPermissions.contains("system:file:list"),
                "租户管理员应持有文件列表权限，实际 " + tenantPermissions);
            Assertions.assertTrue(tenantPermissions.contains("system:file:check"),
                "租户管理员应持有测试套餐授予的查重权限，实际 " + tenantPermissions);
            Assertions.assertTrue(tenantPermissions.contains("system:fileRecycle:clean"),
                "租户管理员应持有回收站清空权限，实际 " + tenantPermissions);
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();

            Response wrongTenant = asToken(tenantToken, DEFAULT_TENANT_ID).get(FILE_PATH);
            assertForbidden(wrongTenant, "租户令牌携带他租户头");
            Assertions.assertEquals(TENANT_FORBIDDEN_MSG, wrongTenant.jsonPath().getString("msg"),
                "租户令牌携带他租户头应返回租户不一致提示");

            byte[] bRootContent = bytes("b-root-" + suffix);
            String bRootName = "b_root_" + suffix + ".txt";
            long bRootId = uploadFileId(tenantToken, tenantId, bRootName, bRootContent, "/", null);
            createdBIds.add(bRootId);
            String bRootRenamed = "b_root_renamed_" + suffix + ".txt";
            assertBizOk(updateFileRequest(asToken(tenantToken, tenantId), bRootId, bRootRenamed,
                "/"));
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + bRootId + " AND tenant_id = " + tenantId + " AND original_name = '"
                + bRootRenamed + "' AND deleted = 0"), "租户本人重命名文件应成功");
            String bDirName = "b_dir_" + suffix;
            long bDirId = createDirOk(tenantToken, tenantId, bDirName, "/");
            createdBIds.add(bDirId);
            byte[] bChildContent = bytes("b-child-" + suffix);
            long bChildId = uploadFileId(tenantToken, tenantId, "b_child_" + suffix + ".txt",
                bChildContent, "/" + bDirName, null);
            createdBIds.add(bChildId);

            byte[] aRootContent = bytes("a-root-" + suffix);
            String aRootName = "a_root_" + suffix + ".txt";
            long aRootId = uploadFileId(adminToken, DEFAULT_TENANT_ID, aRootName, aRootContent,
                "/", null);
            createdAIds.add(aRootId);
            String aDirName = "a_dir_" + suffix;
            long aDirId = createDirOk(adminToken, DEFAULT_TENANT_ID, aDirName, "/");
            createdAIds.add(aDirId);
            byte[] aChildContent = bytes("a-child-" + suffix);
            long aChildId = uploadFileId(adminToken, DEFAULT_TENANT_ID, "a_child_" + suffix
                + ".txt", aChildContent, "/" + aDirName, null);
            createdAIds.add(aChildId);
            String aRecycleName = "a_recycle_" + suffix + ".txt";
            long aRecycleId = uploadFileId(adminToken, DEFAULT_TENANT_ID, aRecycleName, bytes(
                "a-recycle-" + suffix), "/", null);
            createdAIds.add(aRecycleId);
            assertBizOk(deleteFilesRaw(adminToken, DEFAULT_TENANT_ID, List.of(aRecycleId)));
            Assertions.assertEquals(1L, deletedValue(aRecycleId), "平台租户回收站记录应已删除");

            Response bCrossPage = pageRaw(tenantToken, tenantId, aRootName);
            assertBizOk(bCrossPage);
            Assertions.assertTrue(pageIds(bCrossPage).isEmpty(), "跨租户分页不得返回平台租户文件");
            Response bOwnPage = pageRaw(tenantToken, tenantId, bRootRenamed);
            assertBizOk(bOwnPage);
            Assertions.assertTrue(pageIds(bOwnPage).contains(bRootId), "租户本人分页应返回本人文件");

            Response bStats = statisticsRaw(tenantToken, tenantId);
            assertBizOk(bStats);
            Assertions.assertEquals(2L, extractLong(bStats, "data.number", "租户文件统计"),
                "租户文件统计数量应仅统计本人有权限文件（目录不计入）");
            Assertions.assertEquals((long) bRootContent.length + bChildContent.length, extractLong(
                bStats, "data.size", "租户文件统计"), "租户文件统计大小应仅包含本人文件");

            Response bCheckA = checkRaw(tenantToken, tenantId, sha256Hex(aRootContent));
            assertBizOk(bCheckA);
            assertNoData(bCheckA, "跨租户查重不得命中平台租户文件");
            Response bCheckOwn = checkRaw(tenantToken, tenantId, sha256Hex(bRootContent));
            assertBizOk(bCheckOwn);
            Assertions.assertEquals(bRootId, extractId(bCheckOwn, "租户本人查重"),
                "租户查重应命中本人文件");
            Response aCheckOwn = checkRaw(adminToken, DEFAULT_TENANT_ID, sha256Hex(aRootContent));
            assertBizOk(aCheckOwn);
            Assertions.assertEquals(aRootId, extractId(aCheckOwn, "平台租户本人查重"),
                "平台租户查重应命中本人文件");

            Response bCrossSize = calcDirSizeRaw(tenantToken, tenantId, aDirId);
            assertBizRejected(bCrossSize, "跨租户计算目录大小");
            Response bOwnSize = calcDirSizeRaw(tenantToken, tenantId, bDirId);
            assertBizOk(bOwnSize);
            Assertions.assertEquals(bChildContent.length, extractLong(bOwnSize, "data.size",
                "租户本人目录大小"), "租户本人目录大小应正确");
            Response aOwnSize = calcDirSizeRaw(adminToken, DEFAULT_TENANT_ID, aDirId);
            assertBizOk(aOwnSize);
            Assertions.assertEquals(aChildContent.length, extractLong(aOwnSize, "data.size",
                "平台租户目录大小"), "平台租户目录大小应正确");

            Response bCrossUpdate = updateFileRequest(asToken(tenantToken, tenantId), aRootId,
                "b_hijack_" + suffix + ".txt", "/");
            assertBizRejected(bCrossUpdate, "跨租户修改文件");
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + aRootId + " AND original_name = '" + aRootName + "' AND deleted = 0"),
                "跨租户修改不得改变平台租户文件");

            Response mixedDelete = deleteFilesRaw(tenantToken, tenantId, List
                .of(bRootId, aRootId));
            assertBizCode(mixedDelete, "system.file.notFound", "跨租户批量删除整批拒绝");
            Assertions.assertEquals(0L, deletedValue(bRootId), "批量混入越权对象应整批拒绝且不删除本人对象");
            Assertions.assertEquals(0L, deletedValue(aRootId), "批量混入越权对象不得影响平台租户对象");

            Response nullOnlyDelete = deleteFilesRaw(tenantToken, tenantId, Collections
                .singletonList((Long) null));
            assertBizCode(nullOnlyDelete, "system.file.notFound", "仅含空 ID 的批量删除");
            Response nullMixedDelete = deleteFilesRaw(tenantToken, tenantId, Arrays
                .asList(bRootId, (Long) null));
            assertBizCode(nullMixedDelete, "system.file.notFound", "批量混入空 ID 的删除");
            Assertions.assertEquals(0L, deletedValue(bRootId), "批量混入空 ID 应整批拒绝且不删除本人对象");

            assertBizOk(deleteFilesRaw(tenantToken, tenantId, List.of(bRootId)));
            Assertions.assertEquals(1L, deletedValue(bRootId), "租户删除本人文件应进入回收站");
            Response bRecyclePage = recyclePageRaw(tenantToken, tenantId, null);
            assertBizOk(bRecyclePage);
            List<Long> bRecycleIds = pageIds(bRecyclePage);
            Assertions.assertTrue(bRecycleIds.contains(bRootId), "租户回收站应包含本人删除文件");
            Assertions.assertFalse(bRecycleIds.contains(aRecycleId), "租户回收站不得包含平台租户文件");
            Response aRecyclePage = recyclePageRaw(adminToken, DEFAULT_TENANT_ID, aRecycleName);
            assertBizOk(aRecyclePage);
            Assertions.assertTrue(pageIds(aRecyclePage).contains(aRecycleId),
                "平台租户回收站应包含本人删除文件");

            Response bCrossRestore = recycleRestoreRaw(tenantToken, tenantId, aRecycleId);
            assertBizCode(bCrossRestore, "system.file.notFound", "跨租户回收站还原");
            Assertions.assertEquals(1L, deletedValue(aRecycleId), "跨租户还原不得改变平台租户回收记录");
            Response bCrossDelete = recycleDeleteRaw(tenantToken, tenantId, aRecycleId);
            assertBizCode(bCrossDelete, "system.file.notFound", "跨租户回收站彻底删除");
            Assertions.assertEquals(1L, deletedValue(aRecycleId),
                "跨租户彻底删除不得改变平台租户回收记录");

            assertBizOk(recycleRestoreRaw(tenantToken, tenantId, bRootId));
            Assertions.assertEquals(0L, deletedValue(bRootId), "租户还原本人回收文件应成功");
            assertBizOk(deleteFilesRaw(tenantToken, tenantId, List.of(bRootId)));
            Assertions.assertEquals(1L, deletedValue(bRootId), "租户再次删除本人文件应成功入回收站");
            assertBizOk(recycleCleanRaw(tenantToken, tenantId));
            Assertions.assertEquals(bRootId, deletedValue(bRootId),
                "租户清空回收站应彻底删除本人回收记录");
            Assertions.assertEquals(1L, deletedValue(aRecycleId),
                "租户清空回收站不得影响平台租户回收记录");
            Assertions.assertEquals(0L, deletedValue(aRootId), "租户清空回收站不得影响平台租户有效文件");
            Assertions.assertEquals(0L, deletedValue(aChildId), "租户清空回收站不得影响平台租户目录下文件");
            Assertions.assertEquals(0L, deletedValue(aDirId), "租户清空回收站不得影响平台租户目录");
            Response bRecycleAfterClean = recyclePageRaw(tenantToken, tenantId, null);
            assertBizOk(bRecycleAfterClean);
            Assertions.assertTrue(pageIds(bRecycleAfterClean).isEmpty(),
                "租户清空回收站后本人回收站应为空");
            Response bStatsAfterClean = statisticsRaw(tenantToken, tenantId);
            assertBizOk(bStatsAfterClean);
            Assertions.assertEquals(1L, extractLong(bStatsAfterClean, "data.number",
                "清空后租户文件统计"), "租户清空回收站后统计应仅剩有效子文件");
            Assertions.assertEquals((long) bChildContent.length, extractLong(bStatsAfterClean,
                "data.size", "清空后租户文件统计"), "租户清空回收站后统计大小应仅剩有效子文件");
        } finally {
            cleanupPlatformSide();
            String cleanupAdminToken = getAccessToken();
            if (cleanupAdminToken != null) {
                cleanupFilesQuietly(cleanupAdminToken, DEFAULT_TENANT_ID, createdAIds);
            }
            if (tenantToken != null && tenantId != null) {
                cleanupFilesQuietly(tenantToken, tenantId, createdBIds);
            }
            deleteMysqlQuietly("DELETE FROM sys_file WHERE id IN (" + joinIds(createdAIds)
                + ")");
            cleanupPlatformSide();
            if (tenantId != null) {
                deleteQuietly(TENANT_PATH + "/" + tenantId);
            }
            if (packageId != null) {
                deleteQuietly(PACKAGE_PATH + "/" + packageId);
            }
            if (menuInserted) {
                deleteMysqlQuietly("DELETE FROM tenant_package_menu WHERE menu_id = "
                    + checkMenuId);
                deleteMysqlQuietly("DELETE FROM sys_role_menu WHERE menu_id = " + checkMenuId);
                deleteMysqlQuietly("DELETE FROM sys_menu WHERE id = " + checkMenuId);
            }
        }
    }

    @Test
    @SuppressWarnings("java:S5961")
    void uploadProgressAndMultipartOwnershipIsolation() {
        long timestamp = System.currentTimeMillis();
        String suffix = String.valueOf(timestamp);
        String roleCode = "qa_fdb_mp_" + suffix;
        String userAName = "qa_fdb_mpa_" + suffix;
        String userBName = "qa_fdb_mpb_" + suffix;
        String userAPassword = "QaFdb4" + suffix;
        String userBPassword = "QaFdb5" + suffix;
        Long roleId = null;
        Long userAId = null;
        Long userBId = null;
        String tokenA = null;
        String tokenB = null;
        String sharedTaskId = "qa_fdb_shared_task_" + suffix;
        List<Long> createdFileIds = new ArrayList<>();
        List<String> createdUploadIds = new ArrayList<>();
        try {
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            roleId = createRole("QA-FDB-MP-" + suffix, roleCode);
            updateRolePermission(roleId, FILE_MENU_IDS);
            userAId = createUser(userAName, "qa_fdb_mpa_" + suffix, userAPassword, List
                .of(roleId));
            userBId = createUser(userBName, "qa_fdb_mpb_" + suffix, userBPassword, List
                .of(roleId));

            useTenant(DEFAULT_TENANT_ID);
            tokenA = login(userAName, userAPassword);
            useTenant(DEFAULT_TENANT_ID);
            tokenB = login(userBName, userBPassword);
            useTenant(DEFAULT_TENANT_ID);
            loginAsDefaultAdmin();
            Assertions.assertEquals(userAId, userInfo(tokenA, DEFAULT_TENANT_ID).jsonPath()
                .getLong("data.id"), "用户 A 令牌应归属用户 A");
            Assertions.assertEquals(userBId, userInfo(tokenB, DEFAULT_TENANT_ID).jsonPath()
                .getLong("data.id"), "用户 B 令牌应归属用户 B");

            byte[] contentA = bytes("task-a-" + suffix);
            long fileAId = uploadFileId(tokenA, DEFAULT_TENANT_ID, "task_a_" + suffix + ".txt",
                contentA, "/", sharedTaskId);
            createdFileIds.add(fileAId);
            Response progressA = progressRaw(tokenA, DEFAULT_TENANT_ID, sharedTaskId);
            assertBizOk(progressA);
            Assertions.assertEquals("COMPLETED", progressA.jsonPath().getString("data.status"),
                "用户 A 上传完成后进度应为 COMPLETED");
            Assertions.assertEquals(String.valueOf(fileAId), progressA.jsonPath()
                .getString("data.fileId"), "用户 A 进度应指向用户 A 的文件");
            String progressPattern = "file:upload:progress:*:" + sharedTaskId;
            Map<String, String> progressBeforeB = redisSnapshot(progressPattern);
            Assertions.assertEquals(1, progressBeforeB.size(), "进度键应仅包含当前用户 A 的任务");
            final int fileCountBefore = queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0");

            assertUnauthorized(progressRawAnon(sharedTaskId), "匿名查询上传进度");
            Assertions.assertEquals(progressBeforeB, redisSnapshot(progressPattern),
                "匿名查询上传进度不得改变 Redis 状态");
            Response bProgressA = progressRaw(tokenB, DEFAULT_TENANT_ID, sharedTaskId);
            assertBizOk(bProgressA);
            Assertions.assertEquals("NOT_FOUND", bProgressA.jsonPath().getString("data.status"),
                "用户 B 查询用户 A 任务应返回 NOT_FOUND");
            Assertions.assertEquals(0, bProgressA.jsonPath().getInt("data.percentage"),
                "用户 B 查询他人任务进度应无百分比泄漏");
            Assertions.assertEquals(0L, extractLong(bProgressA, "data.bytesRead",
                "用户 B 查询他人任务进度"), "用户 B 查询他人任务已读字节应为 0");
            Assertions.assertNull(bProgressA.jsonPath().getString("data.fileId"),
                "用户 B 查询他人任务不得返回文件 ID");
            Assertions.assertNull(bProgressA.jsonPath().getString("data.url"),
                "用户 B 查询他人任务不得返回文件 URL");
            Assertions.assertFalse(bProgressA.getBody().asString().contains(String.valueOf(
                fileAId)), "用户 B 查询他人任务响应不得包含用户 A 文件标识");
            Assertions.assertEquals(progressBeforeB, redisSnapshot(progressPattern),
                "读取他人上传进度不得改变 Redis 状态");
            Assertions.assertEquals(fileCountBefore, queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0"), "读取他人上传进度不得新增文件");

            byte[] contentB = bytes("task-b-" + suffix);
            long fileBId = uploadFileId(tokenB, DEFAULT_TENANT_ID, "task_b_" + suffix + ".txt",
                contentB, "/", sharedTaskId);
            createdFileIds.add(fileBId);
            Assertions.assertNotEquals(fileAId, fileBId, "不同用户使用同一任务 ID 应生成独立文件");
            Response bProgressOwn = progressRaw(tokenB, DEFAULT_TENANT_ID, sharedTaskId);
            assertBizOk(bProgressOwn);
            Assertions.assertEquals("COMPLETED", bProgressOwn.jsonPath().getString("data.status"),
                "用户 B 上传完成后进度应为 COMPLETED");
            Assertions.assertEquals(String.valueOf(fileBId), bProgressOwn.jsonPath()
                .getString("data.fileId"), "用户 B 进度应指向用户 B 的文件");
            Response aProgressAfter = progressRaw(tokenA, DEFAULT_TENANT_ID, sharedTaskId);
            assertBizOk(aProgressAfter);
            Assertions.assertEquals(String.valueOf(fileAId), aProgressAfter.jsonPath()
                .getString("data.fileId"), "用户 B 写入同名任务不得覆盖用户 A 进度");
            Map<String, String> progressAfterB = redisSnapshot(progressPattern);
            for (Map.Entry<String, String> entry : progressBeforeB.entrySet()) {
                Assertions.assertEquals(entry.getValue(), progressAfterB.get(entry.getKey()),
                    "用户 B 写入同名任务不得改写用户 A 的进度值");
            }
            Assertions.assertEquals(progressBeforeB.size() + 1, progressAfterB.size(),
                "两个用户应各自持有独立的上传进度键");

            byte[] mpContent = bytes("multipart-" + suffix);
            String mpName = "mp_shared_" + suffix + ".txt";
            Response initA = initMultipartRequest(asToken(tokenA, DEFAULT_TENANT_ID), mpName,
                mpContent.length, md5Hex(mpContent), "/");
            assertBizOk(initA);
            String uploadIdA = uploadIdOf(initA);
            createdUploadIds.add(uploadIdA);
            String mpPath = initA.jsonPath().getString("data.path");
            String partPath = mpPath == null ? "/" : mpPath;
            Map<String, String> sessionBefore = redisSnapshot("multipart:*" + uploadIdA + "*");
            Assertions.assertFalse(sessionBefore.isEmpty(), "分片初始化应写入会话与归属键");
            int fileCountBeforeMp = queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0");

            assertUnauthorized(uploadPartRequest(given().header("X-Tenant-Id", "0"), uploadIdA, 1,
                mpContent, partPath), "匿名上传分片");
            assertUnauthorized(given().header("X-Tenant-Id", "0").get(MULTIPART_PATH
                + "/complete/" + uploadIdA), "匿名完成分片");
            assertUnauthorized(given().header("X-Tenant-Id", "0").get(MULTIPART_PATH + "/cancel/"
                + uploadIdA), "匿名取消分片");
            Assertions.assertEquals(sessionBefore, redisSnapshot("multipart:*" + uploadIdA + "*"),
                "匿名分片请求不得改变 Redis 状态");
            Assertions.assertEquals(fileCountBeforeMp, queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0"), "匿名分片请求不得落库");

            Response bPart = uploadPartRaw(tokenB, DEFAULT_TENANT_ID, uploadIdA, 1, mpContent,
                partPath);
            assertBizCode(bPart, "system.file.invalidUploadId", "跨用户上传分片");
            Response bComplete = completeRaw(tokenB, DEFAULT_TENANT_ID, uploadIdA);
            assertBizCode(bComplete, "system.file.invalidUploadId", "跨用户完成分片");
            Response bCancel = cancelRaw(tokenB, DEFAULT_TENANT_ID, uploadIdA);
            assertBizCode(bCancel, "system.file.invalidUploadId", "跨用户取消分片");
            Assertions.assertEquals(sessionBefore, redisSnapshot("multipart:*" + uploadIdA + "*"),
                "跨用户分片操作不得改写他人会话");
            Assertions.assertEquals(fileCountBeforeMp, queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0"), "跨用户分片操作不得落库");

            Response initB = initMultipartRequest(asToken(tokenB, DEFAULT_TENANT_ID), mpName,
                mpContent.length, md5Hex(mpContent), "/");
            assertBizOk(initB);
            String uploadIdB = uploadIdOf(initB);
            createdUploadIds.add(uploadIdB);
            Assertions.assertNotEquals(uploadIdA, uploadIdB,
                "不同用户使用相同参数初始化分片不得复用他人会话");
            Assertions.assertEquals(sessionBefore, redisSnapshot("multipart:*" + uploadIdA + "*"),
                "用户 B 初始化分片不得改写用户 A 会话");
            assertBizOk(cancelRaw(tokenB, DEFAULT_TENANT_ID, uploadIdB));
            Assertions.assertTrue(redisSnapshot("multipart:*" + uploadIdB + "*").isEmpty(),
                "用户 B 取消本人分片后应清理本人会话");

            Response partA = uploadPartRaw(tokenA, DEFAULT_TENANT_ID, uploadIdA, 1, mpContent,
                partPath);
            assertBizOk(partA);
            Assertions.assertTrue(partA.jsonPath().getBoolean("data.success"), "用户 A 上传分片应成功");
            Map<String, String> sessionAfterPart = redisSnapshot("multipart:*" + uploadIdA + "*");
            Assertions.assertNotEquals(sessionBefore, sessionAfterPart,
                "用户 A 上传分片应写入本人分片记录");
            Response bCompleteAfterPart = completeRaw(tokenB, DEFAULT_TENANT_ID, uploadIdA);
            assertBizCode(bCompleteAfterPart, "system.file.invalidUploadId", "跨用户在分片上传后完成分片");
            Assertions.assertEquals(sessionAfterPart,
                redisSnapshot("multipart:*" + uploadIdA + "*"),
                "跨用户完成分片不得改写他人分片会话");
            Assertions.assertEquals(fileCountBeforeMp, queryMysqlInt(
                "SELECT COUNT(*) FROM sys_file WHERE tenant_id = 0"), "跨用户完成分片不得落库");

            Response completeA = completeRaw(tokenA, DEFAULT_TENANT_ID, uploadIdA);
            assertBizOk(completeA);
            long mpFileId = extractId(completeA, "本人完成分片");
            createdFileIds.add(mpFileId);
            Assertions.assertEquals(1, queryMysqlInt("SELECT COUNT(*) FROM sys_file WHERE id = "
                + mpFileId + " AND tenant_id = 0 AND deleted = 0"), "本人完成分片应落库到当前租户");
            Assertions.assertTrue(redisSnapshot("multipart:*" + uploadIdA + "*").isEmpty(),
                "完成分片后应清理本人分片会话");

            byte[] cancelContent = bytes("multipart-cancel-" + suffix);
            Response initM2 = initMultipartRequest(asToken(tokenA, DEFAULT_TENANT_ID),
                "mp_cancel_" + suffix + ".txt", cancelContent.length, md5Hex(cancelContent), "/");
            assertBizOk(initM2);
            String uploadIdM2 = uploadIdOf(initM2);
            createdUploadIds.add(uploadIdM2);
            Map<String, String> m2Before = redisSnapshot("multipart:*" + uploadIdM2 + "*");
            Assertions.assertFalse(m2Before.isEmpty(), "待取消分片会话应写入 Redis");
            Response bCancelM2 = cancelRaw(tokenB, DEFAULT_TENANT_ID, uploadIdM2);
            assertBizCode(bCancelM2, "system.file.invalidUploadId", "跨用户替换 uploadId 取消会话");
            Assertions.assertEquals(m2Before, redisSnapshot("multipart:*" + uploadIdM2 + "*"),
                "跨用户取消不得改写本人分片会话");
            assertBizOk(cancelRaw(tokenA, DEFAULT_TENANT_ID, uploadIdM2));
            Assertions.assertTrue(redisSnapshot("multipart:*" + uploadIdM2 + "*").isEmpty(),
                "本人取消分片后应清理会话");
        } finally {
            cleanupPlatformSide();
            String cleanupToken = getAccessToken();
            if (cleanupToken != null) {
                cleanupFilesQuietly(cleanupToken, DEFAULT_TENANT_ID, createdFileIds);
            }
            if (sharedTaskId != null) {
                deleteRedisQuietly("file:upload:progress:*:" + sharedTaskId);
            }
            for (String uploadId : createdUploadIds) {
                if (uploadId != null) {
                    deleteRedisQuietly("multipart:*" + uploadId + "*");
                }
            }
            cleanupMultipartMappingsQuietly(DEFAULT_TENANT_ID, userAId);
            cleanupMultipartMappingsQuietly(DEFAULT_TENANT_ID, userBId);
            cleanupUsersAndRolesQuietly(nonNullIds(userAId, userBId), nonNullIds(roleId));
        }
    }

    private Response uploadFileRequest(RequestSpecification spec,
        String fileName,
        byte[] content,
        String parentPath,
        String uploadTaskId) {
        RequestSpecification request = spec.queryParam("parentPath", parentPath == null ? "/"
            : parentPath)
            .multiPart("file", fileName, content, "text/plain");
        if (uploadTaskId != null) {
            request.queryParam("uploadTaskId", uploadTaskId);
        }
        return request.post(FILE_UPLOAD_PATH);
    }

    private long uploadFileId(String token,
        Long tenantId,
        String fileName,
        byte[] content,
        String parentPath,
        String uploadTaskId) {
        Response response = uploadFileRequest(asToken(token, tenantId), fileName, content,
            parentPath, uploadTaskId);
        assertBizOk(response);
        return extractId(response, "上传文件 " + fileName);
    }

    private Response commonUploadRequest(RequestSpecification spec,
        String fileName,
        byte[] content,
        String parentPath) {
        return spec.queryParam("parentPath", parentPath == null ? "/" : parentPath)
            .multiPart("file", fileName, content, "text/plain")
            .post(COMMON_UPLOAD_PATH);
    }

    private Response pageRaw(String token, Long tenantId, String originalName) {
        RequestSpecification request = asToken(token, tenantId).queryParam("page", 1)
            .queryParam("size", 50);
        if (originalName != null) {
            request.queryParam("originalName", originalName);
        }
        return request.get(FILE_PATH);
    }

    private Response statisticsRaw(String token, Long tenantId) {
        return asToken(token, tenantId).get(FILE_STATISTICS_PATH);
    }

    private Response uploadConfigRaw(String token, Long tenantId) {
        return asToken(token, tenantId).get(FILE_UPLOAD_CONFIG_PATH);
    }

    private Response progressRaw(String token, Long tenantId, String uploadTaskId) {
        return asToken(token, tenantId).get(FILE_PROGRESS_PATH + uploadTaskId);
    }

    private Response progressRawAnon(String uploadTaskId) {
        return given().header("X-Tenant-Id", "0").get(FILE_PROGRESS_PATH + uploadTaskId);
    }

    private Response checkRaw(String token, Long tenantId, String fileHash) {
        return asToken(token, tenantId).queryParam("fileHash", fileHash).get(FILE_CHECK_PATH);
    }

    private Response createDirRaw(RequestSpecification spec, String name, String parentPath) {
        Map<String, Object> body = new HashMap<>();
        body.put("originalName", name);
        body.put("parentPath", parentPath);
        return spec.contentType(ContentType.JSON).body(body).post(FILE_DIR_PATH);
    }

    private long createDirOk(String token, Long tenantId, String name, String parentPath) {
        Response response = createDirRaw(asToken(token, tenantId), name, parentPath);
        assertBizOk(response);
        return extractId(response, "创建目录 " + name);
    }

    private Response updateFileRequest(RequestSpecification spec,
        long id,
        String originalName,
        String parentPath) {
        Map<String, Object> body = new HashMap<>();
        body.put("originalName", originalName);
        if (parentPath != null) {
            body.put("parentPath", parentPath);
        }
        return spec.contentType(ContentType.JSON).body(body).put(FILE_PATH + "/" + id);
    }

    private Response calcDirSizeRaw(String token, Long tenantId, long id) {
        return asToken(token, tenantId).get(FILE_DIR_PATH + "/" + id + "/size");
    }

    private Response deleteFilesRaw(String token, Long tenantId, List<Long> ids) {
        return asToken(token, tenantId).contentType(ContentType.JSON)
            .body(Map.of("ids", ids))
            .delete(FILE_PATH);
    }

    private Response recyclePageRaw(String token, Long tenantId, String originalName) {
        RequestSpecification request = asToken(token, tenantId).queryParam("page", 1)
            .queryParam("size", 50);
        if (originalName != null) {
            request.queryParam("originalName", originalName);
        }
        return request.get(FILE_RECYCLE_PATH);
    }

    private Response recycleRestoreRaw(String token, Long tenantId, long id) {
        return asToken(token, tenantId).put(FILE_RECYCLE_PATH + "/restore/" + id);
    }

    private Response recycleDeleteRaw(String token, Long tenantId, long id) {
        return asToken(token, tenantId).delete(FILE_RECYCLE_PATH + "/" + id);
    }

    private Response recycleCleanRaw(String token, Long tenantId) {
        return asToken(token, tenantId).delete(FILE_RECYCLE_PATH + "/clean");
    }

    private Response initMultipartRequest(RequestSpecification spec,
        String fileName,
        long fileSize,
        String fileMd5,
        String parentPath) {
        Map<String, Object> body = new HashMap<>();
        body.put("fileName", fileName);
        body.put("fileSize", fileSize);
        body.put("fileMd5", fileMd5);
        body.put("contentType", "text/plain");
        body.put("parentPath", parentPath == null ? "/" : parentPath);
        return spec.contentType(ContentType.JSON).body(body).post(MULTIPART_PATH + "/init");
    }

    private Response uploadPartRequest(RequestSpecification spec,
        String uploadId,
        int partNumber,
        byte[] content,
        String path) {
        return spec.queryParam("uploadId", uploadId)
            .queryParam("partNumber", partNumber)
            .queryParam("path", path)
            .multiPart("file", "part_" + partNumber + ".bin", content, "application/octet-stream")
            .post(MULTIPART_PATH + "/part");
    }

    private Response uploadPartRaw(String token,
        Long tenantId,
        String uploadId,
        int partNumber,
        byte[] content,
        String path) {
        return uploadPartRequest(asToken(token, tenantId), uploadId, partNumber, content, path);
    }

    private Response completeRaw(String token, Long tenantId, String uploadId) {
        return asToken(token, tenantId).get(MULTIPART_PATH + "/complete/" + uploadId);
    }

    private Response cancelRaw(String token, Long tenantId, String uploadId) {
        return asToken(token, tenantId).get(MULTIPART_PATH + "/cancel/" + uploadId);
    }

    private String uploadIdOf(Response response) {
        String uploadId = response.jsonPath().getString("data.uploadId");
        Assertions.assertNotNull(uploadId, "分片初始化响应缺少 data.uploadId，响应体：" + sanitize(response
            .getBody().asString()));
        return uploadId;
    }

    private long extractId(Response response, String stage) {
        Object value = response.jsonPath().get("data.id");
        Assertions.assertNotNull(value, stage + "：响应缺少 data.id，响应体：" + sanitize(response
            .getBody().asString()));
        return Long.parseLong(String.valueOf(value));
    }

    private long extractLong(Response response, String path, String stage) {
        Object value = response.jsonPath().get(path);
        Assertions.assertNotNull(value, stage + "：响应缺少 " + path + "，响应体：" + sanitize(response
            .getBody().asString()));
        return Long.parseLong(String.valueOf(value));
    }

    private List<Long> pageIds(Response response) {
        List<Map<String, Object>> list = response.jsonPath().getList("data.list");
        List<Long> ids = new ArrayList<>();
        if (list == null) {
            return ids;
        }
        for (Map<String, Object> item : list) {
            Object id = item.get("id");
            if (id != null) {
                ids.add(Long.parseLong(String.valueOf(id)));
            }
        }
        return ids;
    }

    private void assertForbidden(Response response, String stage) {
        String body = response.getBody().asString();
        Assertions.assertEquals(403, response.statusCode(), stage + "：期望 HTTP 403，实际 "
            + response.statusCode() + "，响应体：" + sanitize(body));
        Assertions.assertEquals("403", response.jsonPath().getString("code"), stage
            + "：期望业务码 403，响应体：" + sanitize(body));
        Assertions.assertNull(response.jsonPath().get("data"), stage + "：拒绝响应不得携带业务数据");
    }

    private void assertUnauthorized(Response response, String stage) {
        String body = response.getBody().asString();
        Assertions.assertEquals(UNAUTHORIZED_STATUS, response.statusCode(), stage
            + "：期望 HTTP 401，实际 " + response.statusCode() + "，响应体：" + sanitize(body));
        Assertions.assertEquals("401", response.jsonPath().getString("code"), stage
            + "：期望业务码 401，响应体：" + sanitize(body));
        Assertions.assertNull(response.jsonPath().get("data"), stage + "：未认证响应不得携带业务数据");
    }

    private void assertBizCode(Response response, String expectedCode, String stage) {
        String body = response.getBody().asString();
        Assertions.assertEquals(200, response.statusCode(), stage + "：期望 HTTP 200，实际 "
            + response.statusCode() + "，响应体：" + sanitize(body));
        Assertions.assertEquals(expectedCode, response.jsonPath().getString("code"), stage
            + "：期望业务码 " + expectedCode + "，响应体：" + sanitize(body));
        Assertions.assertNull(response.jsonPath().get("data"), stage + "：业务拒绝响应不得携带业务数据");
    }

    private void assertBizRejected(Response response, String stage) {
        String body = response.getBody().asString();
        Assertions.assertEquals(200, response.statusCode(), stage + "：期望 HTTP 200，实际 "
            + response.statusCode() + "，响应体：" + sanitize(body));
        Assertions.assertNotEquals("0", response.jsonPath().getString("code"), stage
            + "：期望业务拒绝但返回成功，响应体：" + sanitize(body));
        Assertions.assertNull(response.jsonPath().get("data"), stage + "：业务拒绝响应不得携带业务数据");
    }

    private void assertNoData(Response response, String stage) {
        Assertions.assertNull(response.jsonPath().get("data"), stage + "，响应体：" + sanitize(response
            .getBody().asString()));
    }

    private long deletedValue(long id) {
        return queryMysqlLong("SELECT deleted FROM sys_file WHERE id = " + id);
    }

    private Long createPackageWithMenus(String name, Set<Long> menuIds) {
        Response response = givenAuth().contentType(ContentType.JSON)
            .body(Map.of("name", name, "menuIds", menuIds))
            .post(PACKAGE_PATH);
        assertBizOk(response);
        return response.jsonPath().getLong("data.id");
    }

    private void cleanupPlatformSide() {
        useTenant(DEFAULT_TENANT_ID);
        try {
            loginAsDefaultAdmin();
        } catch (Exception e) {
            log.warn("L3 清理前重登超管失败，后续清理可能因无权限跳过：{}", e.getMessage());
        }
    }

    private void cleanupFilesQuietly(String token, Long tenantId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<Long> reversed = new ArrayList<>(ids);
        Collections.reverse(reversed);
        for (Long id : reversed) {
            if (id == null) {
                continue;
            }
            try {
                deleteFilesRaw(token, tenantId, List.of(id));
                recycleDeleteRaw(token, tenantId, id);
            } catch (Exception | AssertionError e) {
                log.warn("L3 文件清理请求异常: id={}，原因：{}", id, e.getMessage());
            }
        }
        deleteMysqlQuietly("DELETE FROM sys_file WHERE id IN (" + joinIds(ids) + ")");
    }

    private void cleanupMultipartMappingsQuietly(Long tenantId, Long userId) {
        if (tenantId == null || userId == null) {
            return;
        }
        deleteRedisQuietly("multipart:md5_to_upload:" + tenantId + ":" + userId + ":*");
    }

    private void cleanupUsersAndRolesQuietly(List<Long> userIds, List<Long> roleIds) {
        List<Long> nonNullUserIds = userIds.stream().filter(Objects::nonNull).toList();
        if (!nonNullUserIds.isEmpty()) {
            deleteQuietly(USER_PATH, Map.of("ids", nonNullUserIds));
        }
        List<Long> nonNullRoleIds = roleIds.stream().filter(Objects::nonNull).toList();
        if (!nonNullRoleIds.isEmpty()) {
            deleteQuietly(ROLE_PATH, Map.of("ids", nonNullRoleIds));
        }
    }

    private static List<Long> nonNullIds(Long... ids) {
        return Arrays.stream(ids).filter(Objects::nonNull).toList();
    }

    private String joinIds(List<Long> ids) {
        List<Long> nonNull = ids.stream().filter(Objects::nonNull).toList();
        if (nonNull.isEmpty()) {
            return "NULL";
        }
        return String.join(",", nonNull.stream().map(String::valueOf).toList());
    }

    private void deleteRedisQuietly(String pattern) {
        try {
            deleteRedisByPattern(pattern);
        } catch (Exception | AssertionError e) {
            log.warn("L3 Redis 清理异常: pattern={}，原因：{}", pattern, e.getMessage());
        }
    }

    private void deleteMysqlQuietly(String sql) {
        try {
            execMysql(sql);
        } catch (Exception | AssertionError e) {
            log.warn("L3 MySQL 清理异常: sql={}，原因：{}", sql, e.getMessage());
        }
    }

    private static String runRedisShell(String shellCommand) {
        return runInContainer(REDIS_CONTAINER, "export REDISCLI_AUTH=\"$REDIS_PASSWORD\"; "
            + shellCommand, "Redis 命令");
    }

    private static String runInContainer(String container, String shellCommand, String action) {
        ProcessBuilder builder = new ProcessBuilder("docker", "exec", container, "sh", "-c",
            shellCommand);
        builder.redirectErrorStream(true);
        try {
            Process process = builder.start();
            String output;
            try (InputStream in = process.getInputStream()) {
                output = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
            boolean finished = process.waitFor(60, TimeUnit.SECONDS);
            Assertions.assertTrue(finished, action + " 60 秒未结束");
            Assertions.assertEquals(0, process.exitValue(), action + " 执行失败: " + output.trim());
            return output;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Assertions.fail(action + " 等待被中断");
        } catch (Exception e) {
            return Assertions.fail(action + " 执行异常: " + e.getMessage());
        }
    }

    private static Map<String, String> redisSnapshot(String pattern) {
        String script = "for key in $(redis-cli --scan --pattern '" + pattern + "' | sort); do "
            + "type=$(redis-cli --raw TYPE \"$key\"); "
            + "case \"$type\" in "
            + "string) value=$(redis-cli --raw GET \"$key\");; "
            + "hash) value=$(redis-cli --raw HGETALL \"$key\" | sort | tr '\\n' '|');; "
            + "list) value=$(redis-cli --raw LRANGE \"$key\" 0 -1 | tr '\\n' '|');; "
            + "set) value=$(redis-cli --raw SMEMBERS \"$key\" | sort | tr '\\n' '|');; "
            + "*) value=$type;; esac; "
            + "printf '%s=%s\\n' \"$key\" \"$value\"; done";
        String output = runRedisShell(script);
        Map<String, String> snapshot = new TreeMap<>();
        for (String line : output.split("\\r?\\n")) {
            if (line.isBlank()) {
                continue;
            }
            int separator = line.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            snapshot.put(line.substring(0, separator), line.substring(separator + 1));
        }
        return snapshot;
    }

    private static String md5Hex(byte[] content) {
        return hashHex("MD5", content);
    }

    private static String sha256Hex(byte[] content) {
        return hashHex("SHA-256", content);
    }

    private static String hashHex(String algorithm, byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance(algorithm);
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("摘要算法不可用: " + algorithm, e);
        }
    }

    private static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }
}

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

import static top.continew.admin.system.enums.ImportPolicyEnum.EXIT;
import static top.continew.admin.system.enums.ImportPolicyEnum.SKIP;
import static top.continew.admin.system.enums.ImportPolicyEnum.UPDATE;
import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_ALLOW_CONTAIN_USERNAME;
import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_MIN_LENGTH;
import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_REPETITION_TIMES;
import static top.continew.admin.system.enums.PasswordPolicyEnum.PASSWORD_REQUIRE_SYMBOLS;

import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.file.FileNameUtil;
import cn.hutool.core.io.resource.ResourceUtil;
import cn.hutool.core.lang.UUID;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.CharsetUtil;
import cn.hutool.core.util.EnumUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.validation.ValidationUtil;
import cn.hutool.http.ContentType;
import cn.hutool.json.JSONUtil;
import cn.idev.excel.EasyExcel;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.ahoo.cosid.IdGenerator;
import me.ahoo.cosid.provider.DefaultIdGeneratorProvider;
import net.dreamlu.mica.core.result.R;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import top.continew.admin.auth.adapter.UserImportPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.UserImportRolePolicyLockTargetResolver;
import top.continew.admin.auth.adapter.UserRoleChangePolicyLockTargetResolver;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.auth.support.AuthPolicyWriteLockContext;
import top.continew.admin.auth.support.AuthPolicyWriteLockWithRecheck;
import top.continew.admin.auth.support.UserContextLock;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.constant.DataResourceConstants;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.util.SecureUtils;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.OptionCategoryEnum;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.model.query.UserQuery;
import top.continew.admin.system.model.req.user.UserBasicInfoUpdateReq;
import top.continew.admin.system.model.req.user.UserImportReq;
import top.continew.admin.system.model.req.user.UserImportRowReq;
import top.continew.admin.system.model.req.user.UserPasswordResetReq;
import top.continew.admin.system.model.req.user.UserReq;
import top.continew.admin.system.model.req.user.UserRoleUpdateReq;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.model.resp.user.UserDetailResp;
import top.continew.admin.system.model.resp.user.UserImportParseResp;
import top.continew.admin.system.model.resp.user.UserImportResp;
import top.continew.admin.system.model.resp.user.UserResp;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.DeptService;
import top.continew.admin.system.service.FileService;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.RoleService;
import top.continew.admin.system.service.SessionRefreshTaskManager;
import top.continew.admin.system.service.UserPasswordHistoryService;
import top.continew.admin.system.service.UserRoleService;
import top.continew.admin.system.service.UserService;
import top.continew.admin.system.service.UserSocialService;
import top.continew.admin.system.util.StoragePathUtils;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;
import top.continew.starter.auth.refresh.token.support.UserArgumentPolicyLockTargetResolver;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.core.util.FileUploadUtils;
import top.continew.starter.encrypt.field.util.EncryptHelper;
import top.continew.starter.excel.util.ExcelUtils;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.query.SortQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;
import top.continew.starter.extension.tenant.util.TenantUtils;
import top.continew.starter.storage.domain.model.resp.FileInfo;

import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 用户业务实现
 *
 * @author Charles7c
 * @since 1.0.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl
    extends BaseServiceImpl<UserMapper, UserDO, UserResp, UserDetailResp, UserQuery, UserReq>
    implements UserService {

    private final PasswordEncoder passwordEncoder;
    private final UserPasswordHistoryService userPasswordHistoryService;
    private final UserSocialService userSocialService;
    private final UserRoleService userRoleService;
    private final OptionService optionService;
    private final RoleService roleService;
    private final OnlineUserService onlineUserService;
    private final FileService fileService;
    private final DataFieldPermissionService dataFieldPermissionService;

    @Resource
    private UserContextLock userContextLock;
    @Resource
    private SessionRefreshTaskManager sessionRefreshTaskManager;

    @Resource
    private DeptService deptService;
    @Value("${avatar.support-suffix}")
    private String[] avatarSupportSuffix;
    @Value("${avatar.path}")
    private String avatarPath;

    /**
     * 旧密码校验失败提示
     */
    private static final String OLD_CREDENTIAL_MISMATCH_MSG = "system.user.passwordIncorrect";
    private static final String USER_NOT_FOUND_MSG = "system.user.notFound";
    private static final String FOR_UPDATE_SQL = "FOR UPDATE";
    private static final String FIELD_USERNAME = "username";
    private static final String FIELD_NICKNAME = "nickname";
    private static final String FIELD_EMAIL = "email";
    private static final String FIELD_PHONE = "phone";
    private static final String FIELD_DESCRIPTION = "description";
    private static final String FIELD_GENDER = "gender";
    private static final String FIELD_STATUS = "status";
    private static final String FIELD_DEPT_ID = "deptId";
    private static final String FIELD_ROLE_IDS = "roleIds";
    private static final String DATA_FIELD_HIDDEN_WRITE_MSG = "system.dataField.hiddenWrite";
    private static final String DATA_FIELD_MASK_WRITE_MSG = "system.dataField.maskWrite";
    private static final String DATA_FIELD_READ_ONLY_WRITE_MSG =
        "system.dataField.readOnlyWrite";
    private static final Set<String> USER_NULLABLE_FIELDS = Set.of(FIELD_EMAIL, FIELD_PHONE,
        FIELD_DESCRIPTION);
    private static final List<String> USER_CREATE_REQUIRED_FIELDS = List.of(FIELD_USERNAME,
        FIELD_NICKNAME, FIELD_GENDER, FIELD_DEPT_ID, FIELD_ROLE_IDS);
    private static final List<String> USER_METADATA_FIELDS = List.of(FIELD_USERNAME,
        FIELD_NICKNAME, FIELD_EMAIL, FIELD_PHONE, FIELD_DESCRIPTION, FIELD_DEPT_ID, FIELD_STATUS);
    private static final List<String> USER_UPDATE_FIELDS = List.of(FIELD_USERNAME,
        FIELD_NICKNAME, FIELD_EMAIL, FIELD_PHONE, FIELD_GENDER, FIELD_DEPT_ID, FIELD_ROLE_IDS,
        FIELD_DESCRIPTION, FIELD_STATUS);

    @Override
    public PageResp<UserResp> page(UserQuery query, PageQuery pageQuery) {
        QueryWrapper<UserDO> queryWrapper = this.buildQueryWrapper(query);
        super.sort(queryWrapper, pageQuery);
        IPage<UserDetailResp> page =
            baseMapper.selectUserPage(new Page<>(pageQuery.getPage(), pageQuery
                .getSize()), queryWrapper);
        PageResp<UserResp> pageResp = PageResp.build(page, super.getListClass());
        pageResp.getList().forEach(super::fill);
        // 头像批量装配：一次性解析全部头像 URL，避免分页逐行 N+1 查询
        this.fillAvatars(pageResp.getList());
        dataFieldPermissionService.apply(DataResourceConstants.USER, pageResp.getList());
        return pageResp;
    }

    /**
     * 导出列表
     *
     * @param query     查询条件
     * @param sortQuery 排序参数
     * @param response  响应对象
     * @since 5.0.0
     */
    @Override
    public void export(UserQuery query, SortQuery sortQuery, HttpServletResponse response) {
        List<UserDetailResp> list = this.list(query, sortQuery, this.getDetailClass());
        list.forEach(super::fill);
        this.fillAvatars(list);
        dataFieldPermissionService.apply(DataResourceConstants.USER, list);
        ExcelUtils.export(list, "导出数据", this.getDetailClass(), response);
    }

    /**
     * 批量装配头像访问 URL
     *
     * <p>分页、列表、导出等批量出口统一走这里，一次性解析全部头像，避免逐行调用 resolveUrl
     * 重复加载存储配置。</p>
     *
     * @param list 用户响应列表
     */
    private void fillAvatars(Collection<?> list) {
        if (CollUtil.isEmpty(list)) {
            return;
        }
        List<String> avatars = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof UserResp userResp) {
                avatars.add(userResp.getAvatar());
            } else if (item instanceof UserDetailResp detailResp) {
                avatars.add(detailResp.getAvatar());
            }
        }
        Map<String, String> urlMap = fileService.resolveUrls(avatars);
        for (Object item : list) {
            if (item instanceof UserResp userResp) {
                userResp.setAvatar(urlMap.getOrDefault(userResp.getAvatar(), userResp
                    .getAvatar()));
            } else if (item instanceof UserDetailResp detailResp) {
                detailResp.setAvatar(urlMap.getOrDefault(detailResp.getAvatar(), detailResp
                    .getAvatar()));
            }
        }
    }

    /**
     * 填充数据：头像装配为完整访问 URL
     *
     * <p>头像支持两种形态：本系统库内路径按文件记录所属存储装配为完整 URL，http(s) 第三方
     * 完整链接原样返回。分页、列表、导出等批量出口使用批量装配（见
     * {@link #fillAvatars(Collection)}），本方法服务单条详情等场景。</p>
     *
     * @param obj 待填充信息
     */
    @Override
    protected void fill(Object obj) {
        super.fill(obj);
        if (obj instanceof UserResp userResp) {
            userResp.setAvatar(fileService.resolveUrl(userResp.getAvatar()));
        } else if (obj instanceof UserDetailResp detailResp) {
            detailResp.setAvatar(fileService.resolveUrl(detailResp.getAvatar()));
        }
    }

    @Override
    public UserDetailResp get(Long id) {
        UserDO user = this.getScopedById(id);
        if (user == null) {
            return null;
        }
        UserDetailResp resp = BeanUtil.toBean(user, this.getDetailClass());
        this.fill(resp);
        // 详情用于编辑回填，未配置字段权限时保留原值
        dataFieldPermissionService.apply(DataResourceConstants.USER, List.of(resp), false);
        return resp;
    }

    @Override
    public UserDetailResp getProfile(Long id) {
        UserDO user = super.getById(id);
        AdminMessages.check(user == null, USER_NOT_FOUND_MSG);
        UserDetailResp resp = BeanUtil.toBean(user, this.getDetailClass());
        this.fill(resp);
        // 个人中心展示本人资料，未配置字段权限时保留原值
        dataFieldPermissionService.apply(DataResourceConstants.USER, List.of(resp), false);
        return resp;
    }

    @Override
    public void beforeCreate(UserReq req) {
        this.checkAssignRolePermission(req.getRoleIds(), Collections.emptyList());
        this.checkCreateFieldPermissions(req);
        deptService.checkManageableDepts(Collections.singletonList(req.getDeptId()),
            DataResourceConstants.USER);
        String password =
            SecureUtils.decryptPasswordByRsaPrivateKey(req.getPassword(),
                "auth.password.decryptFailed", true);
        req.setPassword(password);
        this.checkUsernameRepeat(req.getUsername(), null);
        this.checkEmailRepeat(req.getEmail(), null, "system.user.emailDuplicate");
        this.checkPhoneRepeat(req.getPhone(), null, "system.user.phoneDuplicate");
    }

    @Override
    public void afterCreate(UserReq req, UserDO entity) {
        Long userId = entity.getId();
        baseMapper.lambdaUpdate()
            .set(UserDO::getPwdResetTime, LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID))
            .eq(UserDO::getId, userId).update();
        // 保存用户和角色关联
        userRoleService.assignRolesToUser(req.getRoleIds(), userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(cacheNames = CacheConstants.USER_KEY_PREFIX, key = "#id")
    @AuthPolicyWriteLockWithRecheck(value = UserArgumentPolicyLockTargetResolver.class,
        role = UserRoleChangePolicyLockTargetResolver.class)
    public void update(UserReq req, Long id) {
        UserDO oldUser = this.getByIdForUpdate(id);
        List<Long> oldRoleIds = userRoleService.listRoleIdByUserId(id);
        Map<String, DataFieldPermissionResp> fieldPermissions = this.getUserFieldPermissions();
        UserReq effectiveReq = this.composeEffectiveUpdate(req, oldUser, oldRoleIds,
            fieldPermissions);
        this.validateEffectiveUser(effectiveReq);
        this.checkUsernameRepeat(effectiveReq.getUsername(), id);
        this.checkEmailRepeat(effectiveReq.getEmail(), id, "system.user.emailDuplicate");
        this.checkPhoneRepeat(effectiveReq.getPhone(), id, "system.user.phoneDuplicate");
        DisEnableStatusEnum newStatus = effectiveReq.getStatus();
        AdminMessages.check(
            DisEnableStatusEnum.DISABLE.equals(newStatus) && ObjectUtil.equal(id, UserContextHolder
                .getUserId()),
            "system.user.selfDisable");
        boolean deptChanged = ObjectUtil.notEqual(effectiveReq.getDeptId(), oldUser.getDeptId());
        if (deptChanged) {
            deptService.checkManageableDepts(Collections.singletonList(effectiveReq.getDeptId()),
                DataResourceConstants.USER);
        }
        if (Boolean.TRUE.equals(oldUser.getIsSystem())) {
            AdminMessages.check(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, newStatus),
                "system.user.builtInDisable", oldUser
                    .getNickname());
            Collection<Long> disjunctionRoleIds =
                CollUtil.disjunction(effectiveReq.getRoleIds(), oldRoleIds);
            AdminMessages.check(ObjectUtil.isNotEmpty(disjunctionRoleIds),
                "system.user.builtInRoles", oldUser.getNickname());
        }
        this.checkAssignRolePermission(effectiveReq.getRoleIds(), oldRoleIds);
        // 更新信息
        UserDO newUser = BeanUtil.toBean(effectiveReq, UserDO.class);
        newUser.setId(id);
        // 密码只能通过新增、重置密码或修改密码接口变更
        newUser.setPassword(null);
        var updateWrapper = Wrappers.<UserDO>lambdaUpdate().eq(UserDO::getId, id);
        // 显式 null 清空可空字段，避免 updateById 默认跳过 null
        if (effectiveReq.getEmail() == null) {
            updateWrapper.set(UserDO::getEmail, null);
        }
        if (effectiveReq.getPhone() == null) {
            updateWrapper.set(UserDO::getPhone, null);
        }
        if (effectiveReq.getDescription() == null) {
            updateWrapper.set(UserDO::getDescription, null);
        }
        baseMapper.update(newUser, updateWrapper);
        // 保存用户和角色关联
        boolean isSaveUserRoleSuccess =
            userRoleService.assignRolesToUser(effectiveReq.getRoleIds(), id);
        // 如果禁用用户，则踢出在线用户
        if (DisEnableStatusEnum.DISABLE.equals(newStatus)) {
            onlineUserService.kickOut(id);
            return;
        }
        // 角色或部门有变更时同步在线用户上下文，旧令牌下一次请求即按新范围过滤
        if (isSaveUserRoleSuccess || deptChanged) {
            Long currentTenantId = TenantContextHolder.getTenantId();
            Map<Long, List<Long>> taskIdsByUser = this.scheduleContextRefresh(List.of(id));
            TransactionUtils.afterCommit(() -> roleService.refreshUserContexts(List.of(id),
                currentTenantId, taskIdsByUser));
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = UserArgumentPolicyLockTargetResolver.class,
        role = UserRoleChangePolicyLockTargetResolver.class)
    public void delete(List<Long> userIds) {
        AdminMessages.check(CollUtil.contains(userIds, UserContextHolder.getUserId()),
            "system.user.selfDelete");
        List<UserDO> users = baseMapper.selectList(Wrappers.<UserDO>lambdaQuery()
            .select(UserDO::getId, UserDO::getNickname, UserDO::getIsSystem)
            .in(UserDO::getId, userIds)
            .last(FOR_UPDATE_SQL));
        List<Long> existingUserIds = CollUtils.mapToList(users, UserDO::getId);
        Collection<Long> missingUserIds = CollUtil.subtract(userIds, existingUserIds);
        if (ObjectUtil.isNotEmpty(missingUserIds)) {
            throw AdminMessages.business("system.user.selectionMissing",
                CollUtil.join(missingUserIds, StringConstants.COMMA));
        }
        Optional<UserDO> systemUser = users.stream().filter(UserDO::getIsSystem).findFirst();
        AdminMessages.check(systemUser.isPresent(), "system.user.builtInDelete",
            systemUser.orElseGet(UserDO::new)
                .getNickname());
        // 删除用户和角色关联
        userRoleService.deleteByUserIds(userIds);
        // 删除历史密码
        userPasswordHistoryService.deleteByUserIds(userIds);
        // 删除用户绑定的第三方账号信息
        userSocialService.deleteByUserIds(userIds);
        // 删除用户
        super.delete(userIds);
        // 清除用户昵称缓存（逐个失效以广播各节点 L1）
        userIds.forEach(id -> CacheUtils.evict(CacheConstants.USER_KEY_PREFIX, id));
        // 踢出在线用户
        userIds.forEach(onlineUserService::kickOut);
    }

    @Override
    public void downloadImportTemplate(HttpServletResponse response) throws IOException {
        try {
            FileUploadUtils.download(response, ResourceUtil.getStream("templates/import/user.xlsx"),
                "用户导入模板.xlsx");
        } catch (Exception e) {
            log.error("下载用户导入模板失败：{}", e.getMessage(), e);
            response.setCharacterEncoding(CharsetUtil.UTF_8);
            response.setContentType(ContentType.JSON.toString());
            response.getWriter().write(JSONUtil
                .toJsonStr(R.fail(AdminMessages.text("system.user.import.templateFailed"))));
        }
    }

    @Override
    public UserImportParseResp parseImport(MultipartFile file) {
        UserImportParseResp resp = new UserImportParseResp();
        List<UserImportRowReq> importRows;
        // 读取表格数据
        try {
            importRows = EasyExcel.read(file.getInputStream())
                .head(UserImportRowReq.class)
                .sheet()
                .headRowNumber(1)
                .doReadSync();
        } catch (Exception e) {
            log.error("用户导入数据文件解析异常：{}", e.getMessage(), e);
            throw AdminMessages.business("system.user.import.parseFailed");
        }
        // 总计行数
        resp.setTotalRows(importRows.size());
        AdminMessages.check(ObjectUtil.isEmpty(importRows), "system.user.import.formatInvalid");
        // 有效行数：过滤无效数据
        List<UserImportRowReq> validRows = this.filterImportData(importRows);
        resp.setValidRows(validRows.size());
        AdminMessages.check(ObjectUtil.isEmpty(validRows), "system.user.import.formatInvalid");

        // 检测表格内数据是否合法
        Set<String> seenEmails = new HashSet<>();
        boolean hasDuplicateEmail = validRows.stream()
            .map(UserImportRowReq::getEmail)
            .anyMatch(email -> email != null && !seenEmails.add(email));
        AdminMessages.check(hasDuplicateEmail, "system.user.import.duplicateEmails");
        Set<String> seenPhones = new HashSet<>();
        boolean hasDuplicatePhone = validRows.stream()
            .map(UserImportRowReq::getPhone)
            .anyMatch(phone -> phone != null && !seenPhones.add(phone));
        AdminMessages.check(hasDuplicatePhone, "system.user.import.duplicatePhones");

        // 校验是否存在无效角色
        List<String> roleNames =
            validRows.stream().map(UserImportRowReq::getRoleName).distinct().toList();
        int existRoleCount = roleService.countByNames(roleNames);
        AdminMessages.check(existRoleCount < roleNames.size(), "system.user.import.invalidRoles");
        // 校验是否存在无效部门（支持多级部门解析）
        Set<String> deptNames = CollUtils.mapToSet(validRows, UserImportRowReq::getDeptName);
        int existDeptCount = countValidMultiLevelDepts(deptNames);
        AdminMessages.check(existDeptCount < deptNames.size(), "system.user.import.invalidDepts");

        // 查询重复用户
        resp
            .setDuplicateUserRows(countExistByField(validRows, UserImportRowReq::getUsername,
                UserDO::getUsername));
        // 查询重复邮箱
        resp
            .setDuplicateEmailRows(countExistByField(validRows, row -> EncryptHelper.encrypt(row
                .getEmail()), UserDO::getEmail));
        // 查询重复手机
        resp
            .setDuplicatePhoneRows(countExistByField(validRows, row -> EncryptHelper.encrypt(row
                .getPhone()), UserDO::getPhone));

        // 设置导入会话并缓存数据，有效期10分钟
        String importKey = UUID.fastUUID().toString(true);
        RedisUtils.set(CacheConstants.DATA_IMPORT_KEY + importKey, JSONUtil.toJsonStr(validRows),
            Duration
                .ofMinutes(10));
        resp.setImportKey(importKey);
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = UserImportPolicyLockTargetResolver.class,
        role = UserImportRolePolicyLockTargetResolver.class)
    public UserImportResp importUser(UserImportReq req) {
        // 校验导入会话是否过期
        List<UserImportRowReq> importRows;
        try {
            String data = RedisUtils.get(CacheConstants.DATA_IMPORT_KEY + req.getImportKey());
            importRows = JSONUtil.toList(data, UserImportRowReq.class);
            AdminMessages.check(CollUtil.isEmpty(importRows), "validation.user.import.expired");
        } catch (Exception e) {
            log.error("导入异常:", e);
            throw AdminMessages.business("validation.user.import.expired");
        }
        // 已存在数据查询
        List<String> existingEmails = listExistByField(importRows, row -> EncryptHelper.encrypt(row
            .getEmail()), UserDO::getEmail);
        List<String> existingPhones = listExistByField(importRows, row -> EncryptHelper.encrypt(row
            .getPhone()), UserDO::getPhone);
        List<UserDO> existingUsers = listByUsernames(CollUtils
            .mapToList(importRows, UserImportRowReq::getUsername));
        // 已被其他数据范围内的用户占用唯一字段时整批拒绝，避免按新增写入后触发唯一索引冲突
        this.checkImportScopeConflicts(importRows, existingUsers);
        // 导入更新前锁定目标用户行，防止校验后部门被并发移出当前范围
        existingUsers = this.lockScopedUsers(existingUsers);
        List<String> existingUsernames = CollUtils.mapToList(existingUsers, UserDO::getUsername);
        AdminMessages.check(shouldExitImport(req, importRows, existingUsernames, existingEmails,
            existingPhones), "system.user.import.policyRejected");
        Map<String, DataFieldPermissionResp> fieldPermissions = this.getUserFieldPermissions();

        // 基础数据准备
        Map<String, UserDO> userByUsername = existingUsers.stream()
            .collect(Collectors.toMap(UserDO::getUsername, Function.identity()));
        Set<String> systemUsernames = existingUsers.stream()
            .filter(user -> Boolean.TRUE.equals(user.getIsSystem()))
            .map(UserDO::getUsername)
            .collect(Collectors.toSet());
        List<RoleDO> roles = roleService.listByNames(importRows.stream()
            .map(UserImportRowReq::getRoleName)
            .distinct()
            .toList());
        Map<String, RoleDO> roleByName = roles.stream()
            .collect(Collectors.toMap(RoleDO::getName, Function.identity()));
        // 获取多级部门映射
        Map<String, Long> deptIdByName = buildMultiLevelDeptMapping(importRows.stream()
            .map(UserImportRowReq::getDeptName)
            .distinct()
            .toList());

        // 批量操作数据库集合
        List<UserDO> usersToInsert = new ArrayList<>();
        List<UserDO> usersToUpdate = new ArrayList<>();
        List<UserRoleDO> userRoles = new ArrayList<>();
        Set<Long> insertRoleIds = new HashSet<>();
        Set<Long> targetDeptIds = new HashSet<>();
        // ID生成器
        IdGenerator idGenerator = DefaultIdGeneratorProvider.INSTANCE.getShare();
        for (UserImportRowReq row : importRows) {
            if (isSkipUserImport(req, row, existingUsernames, existingPhones, existingEmails)) {
                // 按规则跳过该行
                continue;
            }
            RoleDO role = roleByName.get(row.getRoleName());
            AdminMessages.check(role == null, "system.user.import.roleMissing", row.getRoleName());
            // 系统内置角色不允许通过导入分配
            AdminMessages.check(Boolean.TRUE.equals(role.getIsSystem()),
                "system.user.import.builtInRole", row.getRoleName());
            Long targetDeptId = deptIdByName.get(row.getDeptName());
            boolean isUpdate = UPDATE.validate(req.getDuplicateUser(), row.getUsername(),
                existingUsernames);
            UserDO targetUser = isUpdate ? userByUsername.get(row.getUsername()) : null;
            this.checkImportRowFieldPermissions(row, targetDeptId, isUpdate, req, targetUser,
                fieldPermissions);
            UserDO user = BeanUtil.toBeanIgnoreError(row, UserDO.class);
            user.setGender(
                EnumUtil.getBy(GenderEnum::getDescription, row.getGender(), GenderEnum.UNKNOWN));
            user.setDeptId(targetDeptId);
            targetDeptIds.add(user.getDeptId());
            // 修改 or 新增
            if (isUpdate) {
                AdminMessages.check(systemUsernames.contains(row.getUsername()),
                    "system.user.import.builtInUser", row.getUsername());
                Long userId = targetUser.getId();
                user.setId(userId);
                // 导入更新不允许修改密码
                user.setPassword(null);
                // 仅当导入角色与原角色不一致时才校验分配角色权限，避免单纯更新未改角色的用户也要 updateRole
                this.checkAssignRolePermission(List.of(role.getId()),
                    userRoleService.listRoleIdByUserId(userId));
                usersToUpdate.add(user);
            } else {
                // 新增导入的赋权校验在循环外对角色集合统一执行，避免逐行重复查询角色
                insertRoleIds.add(role.getId());
                user.setId(idGenerator.generate());
                user.setIsSystem(false);
                user.setStatus(req.getDefaultStatus());
                user.setPwdResetTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
                usersToInsert.add(user);
            }
            userRoles.add(new UserRoleDO(user.getId(), role.getId()));
        }
        deptService.checkManageableDepts(targetDeptIds, DataResourceConstants.USER);
        this.checkAssignRolePermission(insertRoleIds, Collections.emptyList());
        AuthPolicyWriteLockContext.requireUsersLocked(usersToUpdate.stream()
            .map(UserDO::getId)
            .toList());
        doImportUser(usersToInsert, usersToUpdate, userRoles);
        // 角色变更后刷新在线用户上下文，完成后恢复当前操作人的上下文；须等事务提交，
        // 否则导入后续步骤失败回滚时，会话里会残留未落库的角色权限
        if (CollUtil.isNotEmpty(usersToUpdate)) {
            List<Long> updatedUserIds =
                usersToUpdate.stream().map(UserDO::getId).distinct().toList();
            Long currentTenantId = TenantContextHolder.getTenantId();
            Map<Long, List<Long>> taskIdsByUser = this.scheduleContextRefresh(updatedUserIds);
            TransactionUtils.afterCommit(() -> {
                UserContext currentContext = UserContextHolder.getContext();
                try {
                    roleService.refreshUserContexts(updatedUserIds, currentTenantId,
                        taskIdsByUser);
                } finally {
                    UserContextHolder.setContext(currentContext, false);
                }
            });
        }
        RedisUtils.delete(CacheConstants.DATA_IMPORT_KEY + req.getImportKey());
        return new UserImportResp(usersToInsert.size() + usersToUpdate.size(), usersToInsert.size(),
            usersToUpdate.size());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(UserArgumentPolicyLockTargetResolver.class)
    public void resetPassword(UserPasswordResetReq req, Long id) {
        this.getByIdForUpdate(id);
        baseMapper.lambdaUpdate()
            .set(UserDO::getPassword, req.getNewPassword())
            .set(UserDO::getPwdResetTime, LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID))
            .eq(UserDO::getId, id)
            .update();
        // 管理员重置密码后，旧设备上的长期凭证也必须全部失效。
        onlineUserService.kickOut(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = UserArgumentPolicyLockTargetResolver.class,
        role = UserRoleChangePolicyLockTargetResolver.class)
    public void updateRole(UserRoleUpdateReq req, Long id) {
        this.getByIdForUpdate(id);
        List<Long> roleIds = req.getRoleIds();
        this.checkAssignRolePermission(roleIds, userRoleService.listRoleIdByUserId(id));
        // 保存用户和角色关联
        userRoleService.assignRolesToUser(roleIds, id);
        // 角色变更须在事务提交后写入会话，回滚时不能留下新角色权限
        Long currentTenantId = TenantContextHolder.getTenantId();
        Map<Long, List<Long>> taskIdsByUser = this.scheduleContextRefresh(List.of(id));
        TransactionUtils.afterCommit(() -> roleService.refreshUserContexts(List.of(id),
            currentTenantId, taskIdsByUser));
    }

    @Override
    public String updateAvatar(MultipartFile avatarFile, Long id) throws IOException {
        String avatarImageType = FileNameUtil.extName(avatarFile.getOriginalFilename());
        if (!StrUtil.equalsAnyIgnoreCase(avatarImageType, avatarSupportSuffix)) {
            throw AdminMessages.business("system.user.avatarType", String
                .join(StringConstants.COMMA, avatarSupportSuffix));
        }
        UserDO user = super.getById(id);
        AdminMessages.check(user == null, USER_NOT_FOUND_MSG);
        // 上传新头像：库内存储相对存储根的路径（不含域名），存储迁移后引用仍可直接访问
        FileInfo fileInfo = fileService.upload(avatarFile, avatarPath);
        String newAvatar = StoragePathUtils.toDbPath(fileInfo.getPath());
        String newUrl = fileInfo.getUrl();
        baseMapper.lambdaUpdate().set(UserDO::getAvatar, newAvatar).eq(UserDO::getId, id).update();
        // 删除原头像：先解析为完整 URL 再比较，避免同一文件被误判导致刚上传的新头像记录
        // 被删除。新头像落盘名为唯一 ID，正常流程下不会与旧头像相同，此处为防御性判断；
        // 旧头像为 http(s) 第三方完整链接时不属于本系统存储，deleteByPath 会跳过；
        // 升级前保存的本系统完整 URL 由 deleteByPath 按存储前缀识别后清理
        String oldAvatar = user.getAvatar();
        if (StrUtil.isNotBlank(oldAvatar)) {
            try {
                if (!StrUtil.equals(fileService.resolveUrl(oldAvatar), newUrl)) {
                    fileService.deleteByPath(oldAvatar);
                }
            } catch (Exception e) {
                // 头像已更新成功，旧头像清理失败不回滚、不影响本次响应
                log.warn("原头像 [{}] 清理失败", oldAvatar, e);
            }
        }
        // 出口直接使用上传结果中的 URL，避免再查一次文件记录
        return newUrl;
    }

    @Override
    @CacheEvict(cacheNames = CacheConstants.USER_KEY_PREFIX, key = "#id")
    public void updateBasicInfo(UserBasicInfoUpdateReq req, Long id) {
        super.getById(id);
        baseMapper.lambdaUpdate()
            .set(UserDO::getNickname, req.getNickname())
            .set(UserDO::getGender, req.getGender())
            .eq(UserDO::getId, id)
            .update();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(UserArgumentPolicyLockTargetResolver.class)
    public void updatePassword(String oldPassword, String newPassword, Long id) {
        AdminMessages.check(ObjectUtil.equal(newPassword, oldPassword),
            "system.user.passwordUnchanged");
        UserDO user = super.getById(id);
        String password = user.getPassword();
        if (StrUtil.isNotBlank(password)) {
            AdminMessages.check(StrUtil.isBlank(oldPassword) || !passwordEncoder
                .matches(oldPassword, password), OLD_CREDENTIAL_MISMATCH_MSG);
        }
        // 校验密码合法性
        int passwordRepetitionTimes = this.checkPassword(newPassword, user);
        // 更新密码和密码重置时间
        baseMapper.lambdaUpdate()
            .set(UserDO::getPassword, newPassword)
            .set(UserDO::getPwdResetTime, LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID))
            .eq(UserDO::getId, id)
            .update();
        // 保存历史密码
        userPasswordHistoryService.add(id, password, passwordRepetitionTimes);
        // 修改密码后全端登出，同时撤销全部长期 Refresh Session。
        onlineUserService.kickOut(id);
    }

    @Override
    public void updatePhone(String newPhone, String oldPassword, Long id) {
        UserDO user = super.getById(id);
        if (StrUtil.isNotBlank(user.getPassword())) {
            AdminMessages
                .check(StrUtil.isBlank(oldPassword) || !passwordEncoder.matches(oldPassword, user
                    .getPassword()), OLD_CREDENTIAL_MISMATCH_MSG);
        }
        this.checkPhoneRepeat(newPhone, id, "system.user.phoneInUse");
        AdminMessages.check(ObjectUtil.equal(newPhone, user.getPhone()),
            "system.user.phoneUnchanged");
        // 更新手机号
        baseMapper.lambdaUpdate().set(UserDO::getPhone, newPhone).eq(UserDO::getId, id).update();
    }

    @Override
    public void updateEmail(String newEmail, String oldPassword, Long id) {
        UserDO user = super.getById(id);
        if (StrUtil.isNotBlank(user.getPassword())) {
            AdminMessages
                .check(StrUtil.isBlank(oldPassword) || !passwordEncoder.matches(oldPassword, user
                    .getPassword()), OLD_CREDENTIAL_MISMATCH_MSG);
        }
        this.checkEmailRepeat(newEmail, id, "system.user.emailInUse");
        AdminMessages.check(ObjectUtil.equal(newEmail, user.getEmail()),
            "system.user.emailUnchanged");
        // 更新邮箱
        baseMapper.lambdaUpdate().set(UserDO::getEmail, newEmail).eq(UserDO::getId, id).update();
    }

    @Override
    public UserDO getByUsername(String username) {
        return baseMapper.selectByUsername(username);
    }

    @Override
    public UserDO getByPhone(String phone) {
        return baseMapper.selectByPhone(phone);
    }

    @Override
    public UserDO getByEmail(String email) {
        return baseMapper.selectByEmail(email);
    }

    @Override
    public Long countByDeptIds(List<Long> deptIds) {
        if (CollUtil.isEmpty(deptIds)) {
            return 0L;
        }
        return baseMapper.countByDeptIds(deptIds);
    }

    @Override
    public List<Long> listIdByDeptId(Long deptId) {
        return baseMapper.selectIdsByDeptId(deptId);
    }

    /**
     * 查询列表
     *
     * @param query     查询条件
     * @param sortQuery 排序参数
     * @return 列表信息
     * @since 5.0.0
     */
    @Override
    public List<UserResp> list(UserQuery query, SortQuery sortQuery) {
        List<UserResp> list = this.list(query, sortQuery, this.getListClass());
        list.forEach(super::fill);
        this.fillAvatars(list);
        dataFieldPermissionService.apply(DataResourceConstants.USER, list);
        return list;
    }

    @Override
    protected <E> List<E> list(UserQuery query, SortQuery sortQuery, Class<E> targetClass) {
        QueryWrapper<UserDO> queryWrapper = this.buildQueryWrapper(query);
        // 设置排序
        super.sort(queryWrapper, sortQuery);
        List<UserDetailResp> userDetails = baseMapper.selectUserList(queryWrapper);
        if (this.getEntityClass() == targetClass) {
            return (List<E>) userDetails;
        }
        return BeanUtil.copyToList(userDetails, targetClass);
    }

    @Override
    protected QueryWrapper<UserDO> buildQueryWrapper(UserQuery query) {
        String description = query.getDescription();
        DisEnableStatusEnum status = query.getStatus();
        List<LocalDateTime> createTimes = query.getCreateTime();
        Long deptId = query.getDeptId();
        List<Long> userIds = query.getUserIds();
        // 获取排除用户 ID 列表
        List<Long> excludedUserIds = null;
        if (query.getRoleId() != null) {
            excludedUserIds = userRoleService.listUserIdByRoleId(query.getRoleId());
        }
        return new QueryWrapper<UserDO>()
            .and(StrUtil.isNotBlank(description), q -> q.like("t1.username", description)
                .or()
                .like("t1.nickname", description)
                .or()
                .like("t1.description", description))
            .eq(status != null, "t1.status", status)
            .between(CollUtil.isNotEmpty(createTimes), "t1.create_time",
                CollUtil.getFirst(createTimes), CollUtil
                    .getLast(createTimes))
            .and(deptId != null, q -> {
                List<Long> deptIds =
                    CollUtils.mapToList(deptService.listChildren(deptId), DeptDO::getId);
                deptIds.add(deptId);
                q.in("t1.dept_id", deptIds);
            })
            .in(CollUtil.isNotEmpty(userIds), "t1.id", userIds)
            .notIn(CollUtil.isNotEmpty(excludedUserIds), "t1.id", excludedUserIds)
            .eq("t1.deleted", 0L);
    }

    /**
     * 导入用户
     *
     * @param usersToInsert     新增用户
     * @param usersToUpdate     修改用户
     * @param userRoles    用户角色关联
     */
    private void doImportUser(List<UserDO> usersToInsert, List<UserDO> usersToUpdate,
        List<UserRoleDO> userRoles) {
        if (CollUtil.isNotEmpty(usersToInsert)) {
            baseMapper.insert(usersToInsert);
        }
        if (CollUtil.isNotEmpty(usersToUpdate)) {
            baseMapper.updateBatchById(usersToUpdate);
            userRoleService.deleteByUserIds(CollUtils.mapToList(usersToUpdate, UserDO::getId));
        }
        if (CollUtil.isNotEmpty(userRoles)) {
            userRoleService.saveBatch(userRoles);
        }
    }

    /**
     * 判断是否跳过导入
     *
     * @param req            导入参数
     * @param row            导入数据
     * @param existingUsernames 导入数据中已存在的用户名
     * @param existingEmails    导入数据中已存在的邮箱
     * @param existingPhones    导入数据中已存在的手机号
     * @return 是否跳过
     */
    private boolean isSkipUserImport(UserImportReq req,
        UserImportRowReq row,
        List<String> existingUsernames,
        List<String> existingPhones,
        List<String> existingEmails) {
        return SKIP.validate(req.getDuplicateUser(), row.getUsername(), existingUsernames)
            || SKIP.validate(req
                .getDuplicateEmail(), row.getEmail(), existingEmails)
            || SKIP.validate(req.getDuplicatePhone(), row
                .getPhone(), existingPhones);
    }

    /**
     * 判断是否退出导入
     *
     * @param req            导入参数
     * @param importRows     导入数据
     * @param existingUsernames 导入数据中已存在的用户名
     * @param existingEmails    导入数据中已存在的邮箱
     * @param existingPhones    导入数据中已存在的手机号
     * @return 是否退出
     */
    private boolean shouldExitImport(UserImportReq req,
        List<UserImportRowReq> importRows,
        List<String> existingUsernames,
        List<String> existingEmails,
        List<String> existingPhones) {
        return importRows.stream()
            .anyMatch(
                row -> EXIT.validate(req.getDuplicateUser(), row.getUsername(),
                    existingUsernames)
                    || EXIT
                        .validate(req.getDuplicateEmail(), row.getEmail(), existingEmails)
                    || EXIT.validate(req
                        .getDuplicatePhone(), row.getPhone(), existingPhones));
    }

    /**
     * 按指定数据集获取数据库已存在的数量
     *
     * @param userRows 导入的数据源
     * @param rowField    导入数据的字段
     * @param dbField     对比数据库的字段
     * @return 存在的数量
     */
    private int countExistByField(List<UserImportRowReq> userRows,
        Function<UserImportRowReq, String> rowField,
        SFunction<UserDO, ?> dbField) {
        List<String> fieldValues = CollUtils.mapToList(userRows, rowField);
        if (fieldValues.isEmpty()) {
            return 0;
        }
        return Math.toIntExact(baseMapper.lambdaQuery().in(dbField, fieldValues).count());
    }

    /**
     * 按指定数据集获取数据库已存在内容
     *
     * @param userRows 导入的数据源
     * @param rowField    导入数据的字段
     * @param dbField     对比数据库的字段
     * @return 存在的内容
     */
    private List<String> listExistByField(List<UserImportRowReq> userRows,
        Function<UserImportRowReq, String> rowField,
        SFunction<UserDO, String> dbField) {
        List<String> fieldValues = CollUtils.mapToList(userRows, rowField);
        if (fieldValues.isEmpty()) {
            return Collections.emptyList();
        }
        List<UserDO> users =
            baseMapper.lambdaQuery().select(dbField).in(dbField, fieldValues).list();
        return CollUtils.mapToList(users, dbField);
    }

    /**
     * 过滤无效的导入用户数据（批量导入不严格校验数据）
     *
     * @param importRows 导入数据
     * @return 过滤并去重后的有效导入数据
     */
    private List<UserImportRowReq> filterImportData(List<UserImportRowReq> importRows) {
        // 校验过滤
        List<UserImportRowReq> validRows = importRows.stream()
            .filter(row -> ValidationUtil.validate(row).isEmpty())
            .toList();
        // 用户名去重
        return validRows.stream()
            .collect(Collectors.toMap(UserImportRowReq::getUsername, user -> user,
                (existing, replacement) -> existing))
            .values()
            .stream()
            .toList();
    }

    /**
     * 检测密码合法性
     *
     * @param password 密码
     * @param user     用户信息
     * @return 密码允许重复使用次数
     */
    private int checkPassword(String password, UserDO user) {
        Map<String, String> policyValueByCode =
            optionService.getByCategory(OptionCategoryEnum.PASSWORD);
        // 密码最小长度
        PASSWORD_MIN_LENGTH.validate(password,
            MapUtil.getInt(policyValueByCode, PASSWORD_MIN_LENGTH.name()), user);
        // 密码是否必须包含特殊字符
        PASSWORD_REQUIRE_SYMBOLS.validate(password,
            MapUtil.getInt(policyValueByCode, PASSWORD_REQUIRE_SYMBOLS
                .name()),
            user);
        // 密码是否允许包含正反序账号名
        PASSWORD_ALLOW_CONTAIN_USERNAME.validate(password, MapUtil
            .getInt(policyValueByCode, PASSWORD_ALLOW_CONTAIN_USERNAME.name()), user);
        // 密码重复使用次数
        int passwordRepetitionTimes =
            MapUtil.getInt(policyValueByCode, PASSWORD_REPETITION_TIMES.name());
        PASSWORD_REPETITION_TIMES.validate(password, passwordRepetitionTimes, user);
        return passwordRepetitionTimes;
    }

    private Map<String, DataFieldPermissionResp> getUserFieldPermissions() {
        List<DataFieldPermissionResp> permissions = dataFieldPermissionService
            .listFieldPermissions(DataResourceConstants.USER);
        AdminMessages.check(CollUtil.isEmpty(permissions),
            "system.dataField.permissionUnavailable");
        Map<String, DataFieldPermissionResp> permissionMap = permissions.stream()
            .collect(Collectors.toMap(DataFieldPermissionResp::getFieldKey, Function.identity(),
                (a, b) -> a, LinkedHashMap::new));
        this.checkRequiredFieldPermissionsPresent(permissionMap);
        return permissionMap;
    }

    /**
     * 校验用户必需字段的权限定义是否齐全。
     *
     * @param permissions 权限映射
     */
    private void checkRequiredFieldPermissionsPresent(
        Map<String, DataFieldPermissionResp> permissions) {
        for (String fieldKey : USER_METADATA_FIELDS) {
            AdminMessages.check(!permissions.containsKey(fieldKey),
                "system.dataField.permissionUnavailable");
        }
    }

    /**
     * 校验创建用户请求中提交字段的写入权限与只读限制。
     *
     * @param req 用户创建请求
     */
    private void checkCreateFieldPermissions(UserReq req) {
        Map<String, DataFieldPermissionResp> permissions = this.getUserFieldPermissions();
        Map<String, Object> submittedValues = new LinkedHashMap<>();
        permissions.keySet().forEach(fieldKey -> {
            if (req.isFieldPresent(fieldKey)) {
                submittedValues.put(fieldKey, BeanUtil.getProperty(req, fieldKey));
            }
        });
        this.checkCreateFieldValues(permissions, submittedValues);
    }

    /**
     * 校验创建用户时各字段值符合字段权限要求。
     *
     * @param permissions 权限映射
     * @param submittedValues 提交的字段值映射
     */
    private void checkCreateFieldValues(Map<String, DataFieldPermissionResp> permissions,
        Map<String, Object> submittedValues) {
        this.checkRequiredFieldPermissionsPresent(permissions);
        for (String fieldKey : USER_CREATE_REQUIRED_FIELDS) {
            DataFieldPermissionResp permission = permissions.get(fieldKey);
            if (permission != null && permission.getAccess() != DataFieldAccessEnum.READ_WRITE) {
                throw AdminMessages.badRequest("system.dataField.createDenied",
                    permission.getFieldName());
            }
        }
        submittedValues.forEach((fieldKey, value) -> {
            DataFieldPermissionResp permission = permissions.get(fieldKey);
            if (permission == null) {
                return;
            }
            DataFieldAccessEnum access = permission.getAccess();
            if (access == DataFieldAccessEnum.HIDDEN) {
                throw AdminMessages.badRequest(DATA_FIELD_HIDDEN_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.MASK) {
                throw AdminMessages.badRequest(DATA_FIELD_MASK_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.READ_ONLY && value != null) {
                throw AdminMessages.badRequest(DATA_FIELD_READ_ONLY_WRITE_MSG,
                    permission.getFieldName());
            }
        });
    }

    /**
     * 合并原用户值与本次提交值，生成遵循字段权限的有效更新请求。
     *
     * @param req 用户更新请求
     * @param oldUser 原用户信息
     * @param oldRoleIds 原角色 ID 列表
     * @param permissions 权限映射
     * @return 有效更新请求
     */
    private UserReq composeEffectiveUpdate(UserReq req, UserDO oldUser, List<Long> oldRoleIds,
        Map<String, DataFieldPermissionResp> permissions) {
        this.checkRequiredFieldPermissionsPresent(permissions);
        UserReq effectiveReq = new UserReq();
        effectiveReq.setUsername(oldUser.getUsername());
        effectiveReq.setNickname(oldUser.getNickname());
        effectiveReq.setEmail(oldUser.getEmail());
        effectiveReq.setPhone(oldUser.getPhone());
        effectiveReq.setGender(oldUser.getGender());
        effectiveReq.setDeptId(oldUser.getDeptId());
        effectiveReq
            .setRoleIds(oldRoleIds == null ? null : new ArrayList<>(oldRoleIds));
        effectiveReq.setDescription(oldUser.getDescription());
        effectiveReq.setStatus(oldUser.getStatus());
        for (String fieldKey : USER_UPDATE_FIELDS) {
            if (!req.isFieldPresent(fieldKey)) {
                continue;
            }
            Object submittedValue = BeanUtil.getProperty(req, fieldKey);
            DataFieldPermissionResp permission = permissions.get(fieldKey);
            DataFieldAccessEnum access =
                permission == null ? DataFieldAccessEnum.READ_WRITE : permission.getAccess();
            if (access == DataFieldAccessEnum.HIDDEN) {
                throw AdminMessages.badRequest(DATA_FIELD_HIDDEN_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.MASK) {
                throw AdminMessages.badRequest(DATA_FIELD_MASK_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.READ_ONLY) {
                AdminMessages.reject(!this.isSameReadOnlyValue(fieldKey, submittedValue, oldUser,
                    oldRoleIds), DATA_FIELD_READ_ONLY_WRITE_MSG, permission.getFieldName());
            } else if (submittedValue == null && !USER_NULLABLE_FIELDS.contains(fieldKey)) {
                this.rejectNullUpdateField(fieldKey, permission);
            } else {
                BeanUtil.setProperty(effectiveReq, fieldKey, submittedValue);
            }
        }
        return effectiveReq;
    }

    /**
     * 判断只读字段提交值是否与现有值一致。
     *
     * @param fieldKey 字段标识
     * @param submittedValue 提交的单字段值
     * @param oldUser 原用户信息
     * @param oldRoleIds 原角色 ID 列表
     * @return 是否未发生变化
     */
    private boolean isSameReadOnlyValue(String fieldKey, Object submittedValue,
        UserDO oldUser, List<Long> oldRoleIds) {
        if (FIELD_ROLE_IDS.equals(fieldKey)) {
            if (!(submittedValue instanceof Collection<?> submitted)) {
                return false;
            }
            Set<Object> submittedSet = new HashSet<>(submitted);
            return submittedSet
                .equals(new HashSet<>(oldRoleIds == null ? List.of() : oldRoleIds));
        }
        return ObjectUtil.equal(submittedValue, BeanUtil.getProperty(oldUser, fieldKey));
    }

    /**
     * 拒绝将必填字段更新为空值。
     *
     * @param fieldKey 字段标识
     * @param permission 字段权限
     */
    private void rejectNullUpdateField(String fieldKey, DataFieldPermissionResp permission) {
        switch (fieldKey) {
            case FIELD_USERNAME -> AdminMessages.reject(true, "validation.username.required");
            case FIELD_NICKNAME -> AdminMessages.reject(true, "validation.nickname.required");
            case FIELD_GENDER -> AdminMessages.reject(true, "validation.user.gender.invalid");
            case FIELD_DEPT_ID -> AdminMessages.reject(true, "validation.user.dept.required");
            case FIELD_ROLE_IDS -> AdminMessages.reject(true, "validation.user.roles.required");
            default -> AdminMessages.reject(true, "system.dataField.nullNotAllowed",
                permission == null ? fieldKey : permission.getFieldName());
        }
    }

    /**
     * 校验合并后的用户信息满足必填约束。
     *
     * @param effectiveReq 合并后的有效用户请求
     */
    private void validateEffectiveUser(UserReq effectiveReq) {
        AdminMessages.reject(StrUtil.isBlank(effectiveReq.getUsername()),
            "validation.username.required");
        AdminMessages.reject(StrUtil.isBlank(effectiveReq.getNickname()),
            "validation.nickname.required");
        AdminMessages.reject(effectiveReq.getGender() == null,
            "validation.user.gender.invalid");
        AdminMessages.reject(effectiveReq.getDeptId() == null,
            "validation.user.dept.required");
        AdminMessages.reject(CollUtil.isEmpty(effectiveReq.getRoleIds()),
            "validation.user.roles.required");
    }

    /**
     * 校验导入行在字段权限约束下可执行创建或更新。
     *
     * @param row 导入行数据
     * @param targetDeptId 目标部门 ID
     * @param update 是否为更新操作
     * @param req 请求参数
     * @param existingUser 已存在的用户
     * @param permissions 权限映射
     */
    private void checkImportRowFieldPermissions(UserImportRowReq row, Long targetDeptId,
        boolean update, UserImportReq req, UserDO existingUser,
        Map<String, DataFieldPermissionResp> permissions) {
        this.checkRequiredFieldPermissionsPresent(permissions);
        Map<String, Object> submittedValues = new LinkedHashMap<>();
        putImportValue(submittedValues, FIELD_USERNAME, row.getUsername());
        putImportValue(submittedValues, FIELD_NICKNAME, row.getNickname());
        putImportValue(submittedValues, FIELD_EMAIL, row.getEmail());
        putImportValue(submittedValues, FIELD_PHONE, row.getPhone());
        putImportValue(submittedValues, FIELD_DESCRIPTION, row.getDescription());
        if (targetDeptId != null) {
            submittedValues.put(FIELD_DEPT_ID, targetDeptId);
        }
        if (!update) {
            if (req.getDefaultStatus() != null) {
                submittedValues.put(FIELD_STATUS, req.getDefaultStatus());
            }
            this.checkCreateFieldValues(permissions, submittedValues);
            return;
        }
        submittedValues.forEach((fieldKey, value) -> {
            DataFieldPermissionResp permission = permissions.get(fieldKey);
            if (permission == null) {
                return;
            }
            DataFieldAccessEnum access = permission.getAccess();
            if (access == DataFieldAccessEnum.HIDDEN) {
                throw AdminMessages.badRequest(DATA_FIELD_HIDDEN_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.MASK) {
                throw AdminMessages.badRequest(DATA_FIELD_MASK_WRITE_MSG,
                    permission.getFieldName());
            }
            if (access == DataFieldAccessEnum.READ_ONLY) {
                Object originalValue = BeanUtil.getProperty(existingUser, fieldKey);
                AdminMessages.reject(!ObjectUtil.equal(value, originalValue),
                    DATA_FIELD_READ_ONLY_WRITE_MSG, permission.getFieldName());
            }
        });
    }

    /**
     * 将非空导入字段值写入字段映射。
     *
     * @param values 字段值映射
     * @param fieldKey 字段标识
     * @param value 字段值
     */
    private void putImportValue(Map<String, Object> values, String fieldKey, String value) {
        if (value != null) {
            values.put(fieldKey, value);
        }
    }

    /**
     * 检查分配角色权限
     * <p>
     * 角色发生变化时，必须具备分配角色权限；新增的角色还必须存在、属于当前租户且非内置角色，
     * 避免通过新增、修改、导入用户接口绕过权限校验。
     * </p>
     *
     * @param newRoleIds 新角色 ID 列表
     * @param oldRoleIds 原角色 ID 列表
     */
    void checkAssignRolePermission(Collection<Long> newRoleIds, Collection<Long> oldRoleIds) {
        Set<Long> distinctNewRoleIds = CollUtil.isEmpty(newRoleIds)
            ? Collections.emptySet()
            : new HashSet<>(newRoleIds);
        Set<Long> distinctOldRoleIds = CollUtil.isEmpty(oldRoleIds)
            ? Collections.emptySet()
            : new HashSet<>(oldRoleIds);
        if (distinctNewRoleIds.equals(distinctOldRoleIds)) {
            return;
        }
        StpUtil.checkPermission("system:user:updateRole");
        Set<Long> addedRoleIds = new HashSet<>(distinctNewRoleIds);
        addedRoleIds.removeAll(distinctOldRoleIds);
        if (!addedRoleIds.isEmpty()) {
            roleService.checkAssignableRoles(addedRoleIds);
        }
    }

    /**
     * 检查用户名是否重复
     *
     * @param username 用户名
     * @param id       ID
     */
    private void checkUsernameRepeat(String username, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(UserDO::getUsername, username)
            .ne(id != null, UserDO::getId, id)
            .exists(), "system.user.usernameDuplicate", username);
    }

    /**
     * 检查邮箱是否重复
     *
     * @param email    邮箱
     * @param id       ID
     * @param messageKey 提示模板
     */
    private void checkEmailRepeat(String email, Long id, String messageKey) {
        AdminMessages.check(StrUtil.isNotBlank(email) && baseMapper.lambdaQuery()
            .eq(UserDO::getEmail, EncryptHelper.encrypt(email))
            .ne(ObjectUtil.isNotNull(id), UserDO::getId, id)
            .exists(), messageKey, email);
    }

    /**
     * 检查手机号码是否重复
     *
     * @param phone    手机号码
     * @param id       ID
     * @param messageKey 提示模板
     */
    private void checkPhoneRepeat(String phone, Long id, String messageKey) {
        AdminMessages.check(StrUtil.isNotBlank(phone) && baseMapper.lambdaQuery()
            .eq(UserDO::getPhone, EncryptHelper.encrypt(phone))
            .ne(ObjectUtil.isNotNull(id), UserDO::getId, id)
            .exists(), messageKey, phone);
    }

    /**
     * 根据用户名获取用户列表
     *
     * @param usernames 用户名列表
     * @return 用户列表
     */
    private List<UserDO> listByUsernames(List<String> usernames) {
        return this.list(Wrappers.<UserDO>lambdaQuery()
            .in(UserDO::getUsername, usernames)
            .select(UserDO::getId, UserDO::getUsername, UserDO::getIsSystem));
    }

    /**
     * 刷新指定用户会话中的角色、权限与部门快照
     *
     * @param userIds 用户 ID 集合
     */
    @Override
    public void refreshContext(Collection<Long> userIds) {
        if (CollUtil.isEmpty(userIds)) {
            return;
        }
        RuntimeException aggregateFailure = null;
        for (Long userId : userIds) {
            try {
                this.updateContext(userId);
            } catch (RuntimeException e) {
                log.error("刷新用户在线会话上下文失败，用户 ID：{}", userId, e);
                aggregateFailure = mergeFailure(aggregateFailure, e);
            }
        }
        if (aggregateFailure != null) {
            throw aggregateFailure;
        }
    }

    /**
     * 为当前租户的用户调度会话上下文刷新。
     *
     * @param userIds 用户 ID 集合
     * @return 按用户分组的任务 ID 映射
     */
    private Map<Long, List<Long>> scheduleContextRefresh(Collection<Long> userIds) {
        Map<Long, List<Long>> taskIdsByUser =
            sessionRefreshTaskManager.schedule(userIds, TenantContextHolder.getTenantId());
        return taskIdsByUser == null ? Map.of() : taskIdsByUser;
    }

    /**
     * 合并聚合异常与新失败异常，跳过同一异常实例。
     *
     * @param aggregateFailure 已聚合的异常
     * @param failure 失败异常
     * @return 合并后的异常
     */
    private static RuntimeException mergeFailure(RuntimeException aggregateFailure,
        RuntimeException failure) {
        if (aggregateFailure == null) {
            return failure;
        }
        if (aggregateFailure != failure) {
            aggregateFailure.addSuppressed(failure);
        }
        return aggregateFailure;
    }

    /**
     * 更新用户上下文信息
     *
     * @param id ID
     */
    private void updateContext(Long id) {
        // 刷新令牌、登录与撤销共用该用户策略锁；读当前会话与重算快照都须在锁内，避免旧快照覆盖新状态
        userContextLock.execute(id, () -> {
            UserContext userContext = UserContextHolder.getContext(id);
            if (userContext == null) {
                return;
            }
            if (!ObjectUtil.equal(id, userContext.getId())) {
                throw new IllegalStateException("用户会话上下文归属不一致");
            }
            // 历史越权关联可能残留外租户用户，刷新会话前按租户归属过滤
            Long currentTenantId = TenantContextHolder.getTenantId();
            Long sessionTenantId =
                userContext.getTenantId() == null ? 0L : userContext.getTenantId();
            if (currentTenantId != null && !ObjectUtil.equal(currentTenantId, sessionTenantId)) {
                return;
            }
            // 提交线程缺失租户上下文时按会话所属租户恢复，避免按默认租户查询串到其他租户数据
            if (currentTenantId == null) {
                TenantUtils.execute(sessionTenantId,
                    () -> this.refreshSessionSnapshot(id, userContext));
                return;
            }
            this.refreshSessionSnapshot(id, userContext);
        });
    }

    /**
     * 刷新指定用户的角色、权限与部门快照，供会话继续使用。
     *
     * @param id 用户 ID
     * @param userContext 用户上下文
     */
    private void refreshSessionSnapshot(Long id, UserContext userContext) {
        userContext.setRoles(roleService.listByUserId(id));
        userContext.setPermissions(roleService.listPermissionByUserId(id));
        // 部门变更后旧令牌须按新部门过滤，会话快照必须一并更新
        UserDO user = baseMapper.selectById(id);
        if (user != null) {
            userContext.setDeptId(user.getDeptId());
        }
        // 目标是他人会话，只写会话不写线程本地，否则当前请求后续会把他人的上下文当作自己的
        UserContextHolder.updateSessionContext(userContext);
    }

    /**
     * 按数据权限查询并锁定用户
     *
     * @param id ID
     * @return 用户信息
     */
    private UserDO getByIdForUpdate(Long id) {
        UserDO user = this.getScopedByIdForUpdate(id);
        AdminMessages.check(user == null, USER_NOT_FOUND_MSG);
        return user;
    }

    /**
     * 按数据权限查询用户
     *
     * <p>身份与鉴权场景（登录、刷新令牌、个人中心）使用不带数据权限的
     * {@code IService#getById}，避免用户尚未建立完整上下文时被行级条件过滤。</p>
     *
     * @param id ID
     * @return 用户信息，不存在或超出数据范围时为 null
     */
    private UserDO getScopedById(Long id) {
        List<UserDO> users = baseMapper.selectList(Wrappers.<UserDO>lambdaQuery()
            .eq(UserDO::getId, id));
        return users.isEmpty() ? null : users.get(0);
    }

    /**
     * 按数据权限查询并锁定用户行
     *
     * <p>写入前在同一事务内锁定目标行，避免校验通过后目标被并发移出当前数据范围。</p>
     *
     * @param id ID
     * @return 用户信息，不存在或超出数据范围时为 null
     */
    private UserDO getScopedByIdForUpdate(Long id) {
        List<UserDO> users = baseMapper.selectList(Wrappers.<UserDO>lambdaQuery()
            .eq(UserDO::getId, id)
            .last(FOR_UPDATE_SQL));
        return users.isEmpty() ? null : users.get(0);
    }

    /**
     * 锁定导入更新的目标用户
     *
     * @param users 按用户名命中的用户
     * @return 锁定后的用户列表
     */
    private List<UserDO> lockScopedUsers(List<UserDO> users) {
        if (CollUtil.isEmpty(users)) {
            return users;
        }
        Set<Long> userIds = CollUtils.mapToSet(users, UserDO::getId);
        List<UserDO> lockedUsers = baseMapper.selectList(Wrappers.<UserDO>lambdaQuery()
            .select(UserDO::getId, UserDO::getUsername, UserDO::getIsSystem, UserDO::getNickname,
                UserDO::getEmail, UserDO::getPhone, UserDO::getDescription, UserDO::getDeptId,
                UserDO::getStatus)
            .in(UserDO::getId, userIds)
            .last(FOR_UPDATE_SQL));
        AdminMessages.check(lockedUsers.size() != userIds.size(), USER_NOT_FOUND_MSG);
        return lockedUsers;
    }

    /**
     * 检查导入数据是否命中当前数据范围外的用户
     *
     * <p>按用户名、邮箱、手机号查询全租户的占用情况，与当前可见用户比对。存在不可见占用时
     * 整批拒绝，避免按新增处理或通过唯一索引错误暴露目标用户信息。</p>
     *
     * @param importRows  导入数据
     * @param scopedUsers 按用户名命中的可见用户
     */
    private void checkImportScopeConflicts(List<UserImportRowReq> importRows,
        List<UserDO> scopedUsers) {
        List<String> usernames = importRows.stream()
            .map(UserImportRowReq::getUsername)
            .distinct()
            .toList();
        List<String> emails = importRows.stream()
            .map(UserImportRowReq::getEmail)
            .filter(StrUtil::isNotBlank)
            .map(EncryptHelper::encrypt)
            .distinct()
            .toList();
        List<String> phones = importRows.stream()
            .map(UserImportRowReq::getPhone)
            .filter(StrUtil::isNotBlank)
            .map(EncryptHelper::encrypt)
            .distinct()
            .toList();
        List<UserDO> conflicts = baseMapper.selectUniqueConflicts(usernames, emails, phones);
        if (CollUtil.isEmpty(conflicts)) {
            return;
        }
        Set<Long> scopedUserIds = new HashSet<>(CollUtils.mapToSet(scopedUsers, UserDO::getId));
        // 唯一字段命中的可见用户可能不含在按用户名查询的结果中，再按全部字段补全可见集合
        List<UserDO> scopedMatches = this.list(Wrappers.<UserDO>lambdaQuery()
            .select(UserDO::getId)
            .and(wrapper -> {
                wrapper.in(UserDO::getUsername, usernames);
                if (CollUtil.isNotEmpty(emails)) {
                    wrapper.or().in(UserDO::getEmail, emails);
                }
                if (CollUtil.isNotEmpty(phones)) {
                    wrapper.or().in(UserDO::getPhone, phones);
                }
            }));
        scopedMatches.forEach(user -> scopedUserIds.add(user.getId()));
        AdminMessages.check(conflicts.stream().anyMatch(user -> !scopedUserIds.contains(user
            .getId())), "system.user.import.scopeDenied");
    }

    /**
     * 统计有效的多级部门数量
     * <p>
     * 支持多级部门路径解析，使用左斜杠(/)作为层级分隔符
     * 例如：公司A/研发部/前端组 或 研发部
     * </p>
     *
     * @param deptNames 部门名称集合
     * @return 有效部门数量
     */
    private int countValidMultiLevelDepts(Set<String> deptNames) {
        AdminMessages.check(ObjectUtil.isEmpty(deptNames), "system.dept.namesRequired");

        int validCount = 0;
        List<String> invalidDepts = new ArrayList<>();

        for (String deptName : deptNames) {
            try {
                findDeptByHierarchicalPath(deptName);
                validCount++;
            } catch (Exception e) {
                invalidDepts.add(deptName);
            }
        }

        if (CollUtil.isNotEmpty(invalidDepts)) {
            throw AdminMessages.business("system.dept.invalidSelection",
                String.join(", ", invalidDepts));
        }

        return validCount;
    }

    /**
     * 构建多级部门映射关系
     * <p>
     * 将部门名称列表转换为部门名称到ID的映射，支持多级部门路径解析
     * </p>
     *
     * @param deptNames 部门名称列表
     * @return 部门名称到ID的映射
     */
    private Map<String, Long> buildMultiLevelDeptMapping(List<String> deptNames) {
        AdminMessages.check(ObjectUtil.isEmpty(deptNames), "system.dept.nameListRequired");

        Map<String, Long> deptIdByName = new HashMap<>();
        for (String deptName : deptNames) {
            DeptDO dept = findDeptByHierarchicalPath(deptName);
            AdminMessages.check(dept == null, "system.dept.nameAmbiguous", deptName);
            deptIdByName.put(deptName, dept.getId());
        }
        return deptIdByName;
    }

    /**
     * 根据层级路径查找部门
     * <p>
     * 支持两种格式：
     * <ul>
     * <li>多级部门：公司A/研发部/前端组</li>
     * <li>单级部门：研发部</li>
     * </ul>
     * 使用左斜杠/作为层级分隔符，会逐级查找对应的部门
     * </p>
     *
     * @param deptPath 部门路径
     * @return 部门信息，未找到或存在歧义时抛出业务异常
     */
    private DeptDO findDeptByHierarchicalPath(String deptPath) {
        AdminMessages.check(StrUtil.isBlank(deptPath), "system.dept.pathRequired");
        return deptPath.contains(StringConstants.SLASH)
            ? findMultiLevelDept(deptPath)
            : findSingleLevelDept(deptPath.trim());
    }

    /**
     * 查找多级部门
     * <p>
     * 从根部门开始逐级查找，确保部门层级关系正确
     * </p>
     *
     * @param deptPath 多级部门路径
     * @return 部门信息，未找到时抛出业务异常
     */
    private DeptDO findMultiLevelDept(String deptPath) {
        String[] pathParts = deptPath.split(StringConstants.SLASH);
        AdminMessages.check(pathParts.length == 0, "system.dept.invalidPath", deptPath);

        // 从根部门开始逐级查找
        DeptDO currentDept = null;
        Long parentId = 0L; // 根部门的 parent_id 为 0

        for (String part : pathParts) {
            String trimmedPart = part.trim();
            AdminMessages.check(StrUtil.isBlank(trimmedPart), "system.dept.emptySegment", deptPath);

            // 查找当前层级下指定名称的部门
            currentDept = deptService.lambdaQuery()
                .eq(DeptDO::getName, trimmedPart)
                .eq(DeptDO::getParentId, parentId)
                .one();

            AdminMessages.check(currentDept == null, "system.dept.pathNotFound", trimmedPart,
                deptPath);
            parentId = currentDept.getId(); // 更新父级ID为当前部门ID
        }

        return currentDept;
    }

    /**
     * 查找单级部门
     * <p>
     * 当只提供部门名称时，检查是否存在多个同名部门
     * 如果存在多个同名部门，则要求用户提供完整的层级路径
     * </p>
     *
     * @param deptName 部门名称
     * @return 部门信息，未找到或存在歧义时抛出业务异常
     */
    private DeptDO findSingleLevelDept(String deptName) {
        // 查找所有同名部门
        List<DeptDO> depts = deptService.lambdaQuery().eq(DeptDO::getName, deptName).list();

        AdminMessages.check(ObjectUtil.isEmpty(depts), "system.dept.nameNotFound", deptName);
        AdminMessages.check(depts.size() > 1, "system.dept.pathAmbiguous", deptName, deptName);

        return depts.get(0);
    }
}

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

package top.continew.admin.tenant.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.extra.spring.SpringUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import me.ahoo.cosid.provider.IdGeneratorProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.api.system.RoleApi;
import top.continew.admin.common.api.system.RoleMenuApi;
import top.continew.admin.common.api.tenant.TenantDataApi;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.enums.RoleCodeEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.model.dto.TenantDTO;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.tenant.constant.TenantCacheConstants;
import top.continew.admin.tenant.constant.TenantConstants;
import top.continew.admin.tenant.mapper.TenantMapper;
import top.continew.admin.tenant.model.entity.TenantDO;
import top.continew.admin.tenant.model.query.TenantQuery;
import top.continew.admin.tenant.model.req.TenantReq;
import top.continew.admin.tenant.model.resp.TenantDetailResp;
import top.continew.admin.tenant.model.resp.TenantResp;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.PackageService;
import top.continew.admin.tenant.service.TenantService;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;
import top.continew.starter.auth.refresh.token.support.TenantArgumentPolicyLockTargetResolver;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.cache.redisson.util.RedisUtils;
import top.continew.starter.core.constant.StringConstants;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 租户业务实现
 *
 * @author 小熊
 * @author Charles7c
 * @since 3.4.1
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenantServiceImpl extends
    BaseServiceImpl<TenantMapper, TenantDO, TenantResp, TenantDetailResp, TenantQuery, TenantReq>
    implements TenantService {

    private final Map<String, TenantDataApi> tenantDataApiMap =
        SpringUtil.getBeansOfType(TenantDataApi.class);
    private final TenantExtensionProperties tenantExtensionProperties;
    private final PackageService packageService;
    private final PackageMenuService packageMenuService;
    private final IdGeneratorProvider idGeneratorProvider;
    private final RoleMenuApi roleMenuApi;
    private final RoleApi roleApi;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(TenantReq req) {
        this.checkNameRepeat(req.getName(), null);
        this.checkDomainRepeat(req.getDomain(), null);
        // 检查套餐
        packageService.checkStatus(req.getPackageId());
        // 生成租户编码
        req.setCode(this.generateCode());
        // 新增信息
        Long id = super.create(req);
        // 初始化租户数据
        req.setId(id);
        tenantDataApiMap
            .forEach((key, value) -> value.init(BeanUtil.copyProperties(req, TenantDTO.class)));
        return id;
    }

    // 套餐清理与租户更新需在同一事务提交，直接调用以复用当前事务
    @SuppressWarnings("java:S6809")
    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(TenantArgumentPolicyLockTargetResolver.class)
    public void update(TenantReq req, Long id) {
        TenantDO tenant = super.getById(id);
        Long oldPackageId = tenant == null ? null : tenant.getPackageId();
        super.update(req, id);
        if (Objects.equals(oldPackageId, req.getPackageId())
            || Objects.equals(id, tenantExtensionProperties.getDefaultTenantId())) {
            return;
        }
        // 套餐是租户服务端菜单上限，变更后须立即收敛角色菜单，不能把越界授权拖到下次启动清理
        List<Long> packageMenuIds = packageMenuService.listMenuIdsByPackageId(req.getPackageId());
        this.cleanupOverPackageRoleMenus(id, packageMenuIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(TenantArgumentPolicyLockTargetResolver.class)
    public void delete(List<Long> ids) {
        // 默认租户承载平台内置用户与角色等种子数据，清除后平台侧失去管理入口
        Long defaultTenantId = tenantExtensionProperties.getDefaultTenantId();
        AdminMessages.check(defaultTenantId != null && CollUtil.isNotEmpty(ids)
            && ids.contains(defaultTenantId), "tenant.account.defaultDelete");
        super.delete(ids);
    }

    @Override
    public void beforeUpdate(TenantReq req, Long id) {
        // 主键与租户编码由服务端生成、管理员账号凭据不随租户更新变更，置空避免外部传入的值落库
        req.setId(null);
        req.setCode(null);
        req.setAdminUsername(null);
        req.setAdminPassword(null);
        this.checkNameRepeat(req.getName(), id);
        this.checkDomainRepeat(req.getDomain(), id);
        TenantDO tenant = super.getById(id);
        // 变更套餐
        if (!Objects.equals(tenant.getPackageId(), req.getPackageId())) {
            packageService.checkStatus(req.getPackageId());
        }
    }

    @Override
    public void afterUpdate(TenantReq req, TenantDO entity) {
        // 租户域名/编码可变更，需同时清 L2 与各节点 L1，否则旧域名会继续解析到本租户
        RedisUtils
            .deleteByPattern(TenantCacheConstants.TENANT_KEY_PREFIX + StringConstants.ASTERISK);
        CacheUtils.evictAll(TenantCacheConstants.TENANT_KEY_PREFIX);
        this.invalidateSessions(entity.getId());
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        // 在租户中执行数据清除
        for (Long id : ids) {
            TenantUtils.execute(id, () -> tenantDataApiMap.forEach((key, value) -> value.clear()));
        }
    }

    @Override
    public void afterDelete(List<Long> ids) {
        // 租户详情（TENANT:{id}）由 RedisUtils 直接写入，租户 ID 缓存则由多级缓存托管，两者需一并清理
        RedisUtils
            .deleteByPattern(TenantCacheConstants.TENANT_KEY_PREFIX + StringConstants.ASTERISK);
        CacheUtils.evictAll(TenantCacheConstants.TENANT_KEY_PREFIX);
    }

    @Override
    public Long getIdByDomain(String domain) {
        return this.getCachedId(domain, () -> baseMapper.lambdaQuery()
            .select(TenantDO::getId)
            .eq(TenantDO::getDomain, domain)
            .oneOpt()
            .map(TenantDO::getId)
            .orElse(null));
    }

    @Override
    public Long getIdByCode(String code) {
        return this.getCachedId(code, () -> baseMapper.lambdaQuery()
            .select(TenantDO::getId)
            .eq(TenantDO::getCode, code)
            .oneOpt()
            .map(TenantDO::getId)
            .orElse(null));
    }

    /**
     * 带多级缓存的租户 ID 查询
     *
     * <p>
     * 查询结果为 null 时不写缓存，与 {@code @Cacheable} 的 unless 语义一致。
     * </p>
     *
     * @param key    缓存键（域名或编码）
     * @param loader 回源查询
     * @return 租户 ID（不存在时为 null）
     */
    // S4276：loader 需以 null 表示「租户不存在」，无法换成原生 LongSupplier
    @SuppressWarnings("java:S4276")
    private Long getCachedId(String key, Supplier<Long> loader) {
        Long cachedId = CacheUtils.get(TenantCacheConstants.TENANT_KEY_PREFIX, key);
        if (cachedId != null) {
            return cachedId;
        }
        Long id = loader.get();
        if (id != null) {
            CacheUtils.put(TenantCacheConstants.TENANT_KEY_PREFIX, key, id);
        }
        return id;
    }

    @Override
    public void checkStatus(Long id) {
        // 默认租户
        if (tenantExtensionProperties.getDefaultTenantId() != null
            && tenantExtensionProperties.getDefaultTenantId().equals(id)) {
            return;
        }
        TenantDO tenant = this.getById(id);
        AdminMessages.check(tenant == null, "tenant.account.notFound");
        AdminMessages.check(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, tenant.getStatus()),
            "tenant.account.disabled");
        AdminMessages.check(tenant.getExpireTime() != null && tenant.getExpireTime()
            .isBefore(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID)),
            "tenant.account.expired");
        // 检查套餐
        packageService.checkStatus(tenant.getPackageId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTenantMenu(List<Long> newMenuIds, Long packageId) {
        List<Long> tenantIds = this.listIdByPackageId(packageId);
        if (CollUtil.isEmpty(tenantIds)) {
            return;
        }
        List<Runnable> afterCommitActions = new ArrayList<>();
        Set<TenantRole> scheduledRoles = new HashSet<>();
        afterCommitActions
            .add(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
        // 所有租户角色：删除旧菜单
        for (Long tenantId : tenantIds) {
            TenantUtils.execute(tenantId, () -> {
                Set<Long> affectedRoleIds = roleMenuApi.listRoleIdByNotInMenuIds(newMenuIds);
                // 删除旧菜单
                roleMenuApi.deleteByNotInMenuIds(newMenuIds);
                // 复用事务提交后刷新，避免提交前把未落库的菜单变更写入在线会话
                affectedRoleIds.forEach(roleId -> addRoleRefreshAction(afterCommitActions,
                    scheduledRoles, tenantId, roleId));
            });
        }
        // 租户管理员：新增菜单
        for (Long tenantId : tenantIds) {
            TenantUtils.execute(tenantId, () -> {
                Long roleId = roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode());
                if (roleId == null) {
                    return;
                }
                roleMenuApi.add(newMenuIds, roleId);
                addRoleRefreshAction(afterCommitActions, scheduledRoles, tenantId, roleId);
            });
        }
        TransactionUtils.afterCommitEach(afterCommitActions);
    }

    @Override
    public void invalidateSessionsByPackageId(Long packageId) {
        this.listIdByPackageId(packageId).forEach(this::invalidateSessions);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cleanupOverPackageRoleMenus(Long tenantId, List<Long> packageMenuIds) {
        TenantUtils.execute(tenantId, () -> {
            Set<Long> affectedRoleIds = new HashSet<>(roleMenuApi
                .deleteOverPackageMenusForNonSystemRoles(packageMenuIds));
            // 菜单上限以租户管理员角色为真值，启动时同步收敛该角色，避免内置角色越界反向放大套餐
            Long tenantAdminRoleId = roleApi.getIdByCode(RoleCodeEnum.TENANT_ADMIN.getCode());
            if (tenantAdminRoleId != null && roleMenuApi.add(packageMenuIds, tenantAdminRoleId)) {
                affectedRoleIds.add(tenantAdminRoleId);
            }
            if (CollUtil.isEmpty(affectedRoleIds)) {
                return;
            }
            List<Runnable> afterCommitActions = new ArrayList<>();
            Set<TenantRole> scheduledRoles = new HashSet<>();
            afterCommitActions
                .add(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
            affectedRoleIds.forEach(roleId -> addRoleRefreshAction(afterCommitActions,
                scheduledRoles, tenantId, roleId));
            // 会话失效须在当前事务内注册，由会话组件自行挂载提交后回调；在提交后回调中再注册会因同步已清理而不执行
            tenantDataApiMap.forEach((key, value) -> value.invalidateSessions());
            // 越界授权已撤销，提交后刷新受影响角色上下文，避免旧令牌携带超额权限继续访问
            TransactionUtils.afterCommitEach(afterCommitActions);
            log.warn("租户 [{}] 收敛租户管理员角色并清理非内置角色超套餐菜单授权：受影响角色 {}，已强制失效该租户会话",
                tenantId, affectedRoleIds);
        });
    }

    @Override
    public Long countByPackageIds(List<Long> packageIds) {
        return baseMapper.lambdaQuery().in(TenantDO::getPackageId, packageIds).count();
    }

    /**
     * 检查名称是否重复
     *
     * @param name 名称
     * @param id   ID
     */
    private void checkNameRepeat(String name, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(TenantDO::getName, name)
            .ne(id != null, TenantDO::getId, id)
            .exists(), "tenant.account.nameDuplicate", name);
    }

    /**
     * 检查域名是否重复
     *
     * @param domain 域名
     * @param id     ID
     */
    private void checkDomainRepeat(String domain, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(TenantDO::getDomain, domain)
            .ne(id != null, TenantDO::getId, id)
            .exists(), "tenant.account.domainDuplicate", domain);
    }

    /**
     * 生成租户编码
     *
     * @return 租户编码
     */
    private String generateCode() {
        String code;
        do {
            code = idGeneratorProvider.getRequired(TenantConstants.CODE_GENERATOR_KEY)
                .generateAsString();
        } while (baseMapper.lambdaQuery().eq(TenantDO::getCode, code).exists());
        return code;
    }

    /**
     * 根据套餐 ID 查询租户 ID 列表
     *
     * @param id 套餐 ID
     * @return 租户 ID 列表
     */
    private List<Long> listIdByPackageId(Long id) {
        return baseMapper.lambdaQuery()
            .select(TenantDO::getId)
            .eq(TenantDO::getPackageId, id)
            .list()
            .stream()
            .map(TenantDO::getId)
            .toList();
    }

    /**
     * 在指定租户上下文内使全部会话失效。
     *
     * @param tenantId 租户 ID
     */
    private void invalidateSessions(Long tenantId) {
        TenantUtils.execute(tenantId,
            () -> tenantDataApiMap.forEach((key, value) -> value.invalidateSessions()));
    }

    /**
     * 为受影响角色用户补充会话上下文刷新动作。
     *
     * @param actions 待执行动作列表
     * @param scheduledRoles 已调度刷新的租户角色集合
     * @param tenantId 租户 ID
     * @param roleId 角色 ID
     */
    private void addRoleRefreshAction(List<Runnable> actions,
        Set<TenantRole> scheduledRoles,
        Long tenantId,
        Long roleId) {
        if (!scheduledRoles.add(new TenantRole(tenantId, roleId))) {
            return;
        }
        Map<Long, List<Long>> taskIdsByUser = roleApi.scheduleRoleUserContextRefresh(roleId);
        if (CollUtil.isEmpty(taskIdsByUser)) {
            return;
        }
        List<Long> userIds = List.copyOf(taskIdsByUser.keySet());
        actions.add(() -> TenantUtils.execute(tenantId,
            () -> roleApi.refreshUserContexts(userIds, tenantId, taskIdsByUser)));
    }

    private record TenantRole(Long tenantId, Long roleId) {
    }
}

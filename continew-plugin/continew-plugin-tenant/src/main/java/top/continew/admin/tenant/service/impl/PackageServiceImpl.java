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

import cn.hutool.core.util.ObjectUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.tenant.auth.PackageTenantPolicyLockTargetResolver;
import top.continew.admin.tenant.mapper.PackageMapper;
import top.continew.admin.tenant.model.entity.PackageDO;
import top.continew.admin.tenant.model.query.PackageQuery;
import top.continew.admin.tenant.model.req.PackageReq;
import top.continew.admin.tenant.model.resp.PackageDetailResp;
import top.continew.admin.tenant.model.resp.PackageResp;
import top.continew.admin.tenant.service.PackageMenuService;
import top.continew.admin.tenant.service.PackageService;
import top.continew.admin.tenant.service.TenantService;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;

import jakarta.annotation.Resource;
import java.util.List;

/**
 * 套餐业务实现
 *
 * @author 小熊
 * @author Charles7c
 * @since 3.4.1
 */
@Service
@RequiredArgsConstructor
public class PackageServiceImpl extends
    BaseServiceImpl<PackageMapper, PackageDO, PackageResp, PackageDetailResp, PackageQuery, PackageReq>
    implements PackageService {

    private final PackageMenuService packageMenuService;
    @Lazy
    @Resource
    private TenantService tenantService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(PackageReq req) {
        this.checkNameRepeat(req.getName(), null);
        // 新增信息
        Long id = super.create(req);
        // 保存套餐和菜单关联
        packageMenuService.add(req.getMenuIds(), id);
        return id;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(PackageTenantPolicyLockTargetResolver.class)
    public void update(PackageReq req, Long id) {
        this.checkNameRepeat(req.getName(), id);
        // 更新信息
        super.update(req, id);
        // 保存套餐和菜单关联
        boolean isSaveMenuSuccess = packageMenuService.add(req.getMenuIds(), id);
        // 套餐状态、权限或其他配置变化后，关联租户的旧会话统一重新认证；会话失效回调先于菜单刷新回调注册，避免前者因后者提交后异常被跳过
        tenantService.invalidateSessionsByPackageId(id);
        if (isSaveMenuSuccess) {
            // 更新租户菜单
            tenantService.updateTenantMenu(req.getMenuIds(), id);
        }
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        AdminMessages.check(tenantService.countByPackageIds(ids) > 0, "tenant.package.inUse");
    }

    @Override
    public void checkStatus(Long id) {
        PackageDO entity = this.getById(id);
        AdminMessages.check(ObjectUtil.equal(DisEnableStatusEnum.DISABLE, entity.getStatus()),
            "tenant.package.disabled");
    }

    /**
     * 名称是否存在
     *
     * @param name 名称
     * @param id   ID
     */
    private void checkNameRepeat(String name, Long id) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(PackageDO::getName, name)
            .ne(id != null, PackageDO::getId, id)
            .exists(), "tenant.package.nameDuplicate", name);
    }
}

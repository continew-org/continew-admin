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

import cn.dev33.satoken.exception.SaTokenException;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.DesensitizedUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataMaskTypeEnum;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.resp.data.DataFieldPermissionResp;
import top.continew.admin.system.service.DataFieldPermissionService;
import top.continew.admin.system.service.DataResourceService;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 数据字段权限业务实现
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class DataFieldPermissionServiceImpl implements DataFieldPermissionService {

    private final DataResourceService dataResourceService;
    private final RoleDataFieldMapper roleDataFieldMapper;

    @Override
    public Map<String, DataFieldAccessEnum> getAccessMap(Long resourceId,
        Collection<Long> roleIds) {
        if (CollUtil.isEmpty(roleIds)) {
            return Collections.emptyMap();
        }
        return this.getAccessMap(dataResourceService.listFields(resourceId), roleIds);
    }

    private Map<String, DataFieldAccessEnum> getAccessMap(List<DataResourceFieldDO> fields,
        Collection<Long> roleIds) {
        if (CollUtil.isEmpty(roleIds) || CollUtil.isEmpty(fields)) {
            return Collections.emptyMap();
        }
        Set<Long> fieldIds =
            fields.stream().map(DataResourceFieldDO::getId).collect(Collectors.toSet());
        List<RoleDataFieldDO> roleFields = roleDataFieldMapper.lambdaQuery()
            .in(RoleDataFieldDO::getRoleId, roleIds)
            .in(RoleDataFieldDO::getResourceFieldId, fieldIds)
            .list();
        if (CollUtil.isEmpty(roleFields)) {
            return Collections.emptyMap();
        }
        Map<Long, List<DataFieldAccessEnum>> accessMap = roleFields.stream()
            .collect(Collectors.groupingBy(RoleDataFieldDO::getResourceFieldId,
                Collectors.mapping(RoleDataFieldDO::getAccess, Collectors.toList())));
        return fields.stream()
            .filter(field -> accessMap.containsKey(field.getId()))
            .collect(Collectors.toMap(DataResourceFieldDO::getFieldKey, field -> this
                .mergeAccess(accessMap.get(field.getId()))));
    }

    @Override
    public List<DataFieldPermissionResp> listFieldPermissions(String resourceKey) {
        Set<Long> roleIds = this.requireCurrentRoleIds();
        DataResourceDO resource = dataResourceService.getByKey(resourceKey);
        AdminMessages.check(resource == null, "system.dataResource.unavailable", resourceKey);
        List<DataResourceFieldDO> fields = dataResourceService.listFields(resource.getId());
        Map<String, DataFieldAccessEnum> accessMap = UserContextHolder.isSuperAdmin()
            ? Collections.emptyMap()
            : this.getAccessMap(fields, roleIds);
        return fields.stream().map(field -> {
            boolean writable = Boolean.TRUE.equals(field.getWritable());
            DataFieldAccessEnum access = accessMap.get(field.getFieldKey());
            if (access == null) {
                access = writable ? DataFieldAccessEnum.READ_WRITE : DataFieldAccessEnum.READ_ONLY;
            } else if (!writable && access == DataFieldAccessEnum.READ_WRITE) {
                access = DataFieldAccessEnum.READ_ONLY;
            }
            DataFieldPermissionResp resp = new DataFieldPermissionResp();
            resp.setFieldKey(field.getFieldKey());
            resp.setFieldName(field.getFieldName());
            resp.setWritable(writable);
            resp.setAccess(access);
            return resp;
        }).toList();
    }

    @Override
    public void apply(String resourceKey, Collection<?> list, boolean maskByDefault) {
        if (CollUtil.isEmpty(list) || !StpUtil.isLogin() || UserContextHolder.isSuperAdmin()) {
            return;
        }
        Set<Long> roleIds = UserContextHolder.getContext()
            .getRoles()
            .stream()
            .map(RoleContext::getId)
            .collect(Collectors.toSet());
        if (CollUtil.isEmpty(roleIds)) {
            return;
        }
        DataResourceDO resource = dataResourceService.getByKey(resourceKey);
        if (resource == null) {
            return;
        }
        Map<String, DataResourceFieldDO> fieldMap = dataResourceService.mapFields(resource.getId());
        if (CollUtil.isEmpty(fieldMap)) {
            return;
        }
        Map<String, DataFieldAccessEnum> accessMap = this.getAccessMap(resource.getId(), roleIds);
        list.forEach(item -> this.applyItem(item, accessMap, fieldMap, maskByDefault));
    }

    @Override
    public String mask(DataResourceFieldDO field, String value) {
        if (StrUtil.isEmpty(value)) {
            return value;
        }
        DataMaskTypeEnum maskType = field.getMaskType();
        if (maskType == null) {
            return DesensitizedUtil.firstMask(value);
        }
        return switch (maskType) {
            case MOBILE_PHONE -> DesensitizedUtil.mobilePhone(value);
            case EMAIL -> DesensitizedUtil.email(value);
            case ID_CARD -> DesensitizedUtil.idCardNum(value, 1, 2);
            case CHINESE_NAME -> DesensitizedUtil.chineseName(value);
            default -> DesensitizedUtil.firstMask(value);
        };
    }

    /**
     * 获取当前登录用户的角色 ID 集合，未登录或上下文缺失时拒绝。
     *
     * @return 当前用户角色 ID 集合
     */
    private Set<Long> requireCurrentRoleIds() {
        boolean login;
        try {
            login = StpUtil.isLogin();
        } catch (SaTokenException e) {
            login = false;
        }
        AdminMessages.check(!login, "system.dataPermission.loginRequired");
        UserContext context;
        try {
            context = UserContextHolder.getContext();
        } catch (SaTokenException e) {
            context = null;
        }
        if (context == null || context.getId() == null) {
            throw AdminMessages.business("system.dataPermission.contextMissing");
        }
        Set<RoleContext> roles = context.getRoles();
        if (roles == null || roles.stream()
            .anyMatch(role -> role == null || role.getId() == null)) {
            throw AdminMessages.business("system.dataPermission.contextMissing");
        }
        return roles.stream()
            .map(RoleContext::getId)
            .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /**
     * 合并多个字段访问策略，按隐藏、脱敏、只读、可写优先级取最终策略。
     *
     * @param accesses 字段访问策略集合
     * @return 合并后的访问策略
     */
    private DataFieldAccessEnum mergeAccess(List<DataFieldAccessEnum> accesses) {
        if (accesses.stream().anyMatch(access -> access == DataFieldAccessEnum.HIDDEN)) {
            return DataFieldAccessEnum.HIDDEN;
        }
        if (accesses.stream().anyMatch(access -> access == DataFieldAccessEnum.MASK)) {
            return DataFieldAccessEnum.MASK;
        }
        if (accesses.stream().anyMatch(access -> access == DataFieldAccessEnum.READ_ONLY)) {
            return DataFieldAccessEnum.READ_ONLY;
        }
        return DataFieldAccessEnum.READ_WRITE;
    }

    /**
     * 按字段权限对响应对象执行脱敏或清空处理。
     *
     * @param item 待处理数据对象
     * @param accessMap 按字段标识映射的访问策略
     * @param fieldMap 按字段标识映射的字段定义
     * @param maskByDefault 未配置字段是否默认脱敏
     */
    private void applyItem(Object item,
        Map<String, DataFieldAccessEnum> accessMap,
        Map<String, DataResourceFieldDO> fieldMap,
        boolean maskByDefault) {
        fieldMap.forEach((fieldKey, field) -> {
            if (BeanUtil.getPropertyDescriptor(item.getClass(), fieldKey) == null) {
                return;
            }
            DataFieldAccessEnum access = accessMap.get(fieldKey);
            if (access == null) {
                if (!maskByDefault || field.getMaskType() == null
                    || field.getMaskType() == DataMaskTypeEnum.DEFAULT) {
                    return;
                }
                access = DataFieldAccessEnum.MASK;
            }
            Object value = BeanUtil.getProperty(item, fieldKey);
            if (value == null) {
                return;
            }
            if (access == DataFieldAccessEnum.HIDDEN) {
                BeanUtil.setProperty(item, fieldKey, null);
            } else if (access == DataFieldAccessEnum.MASK && value instanceof String text) {
                BeanUtil.setProperty(item, fieldKey, this.mask(field, text));
            }
        });
    }
}

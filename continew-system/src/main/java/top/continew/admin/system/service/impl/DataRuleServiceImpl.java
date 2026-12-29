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

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.RoleArgumentPolicyLockTargetResolver;
import top.continew.admin.auth.adapter.RoleUserPolicyLockTargetResolver;
import top.continew.admin.auth.support.AuthPolicyWriteLockWithRecheck;
import top.continew.admin.common.enums.DisEnableStatusEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.DataFieldAccessEnum;
import top.continew.admin.system.enums.DataRuleLogicEnum;
import top.continew.admin.system.enums.DataRuleOperatorEnum;
import top.continew.admin.system.enums.DataValueSourceEnum;
import top.continew.admin.system.enums.DataValueTypeEnum;
import top.continew.admin.system.mapper.data.DataRuleConditionMapper;
import top.continew.admin.system.mapper.data.DataRuleMapper;
import top.continew.admin.system.mapper.data.RoleDataFieldMapper;
import top.continew.admin.system.mapper.data.RoleDataRuleMapper;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataResourceFieldDO;
import top.continew.admin.system.model.entity.data.DataRuleConditionDO;
import top.continew.admin.system.model.entity.data.DataRuleDO;
import top.continew.admin.system.model.entity.data.RoleDataFieldDO;
import top.continew.admin.system.model.entity.data.RoleDataRuleDO;
import top.continew.admin.system.model.req.data.DataRuleConditionReq;
import top.continew.admin.system.model.req.data.DataRuleReq;
import top.continew.admin.system.model.req.data.RoleDataFieldReq;
import top.continew.admin.system.model.req.data.RoleDataPermissionReq;
import top.continew.admin.system.model.resp.data.DataResourceFieldResp;
import top.continew.admin.system.model.resp.data.DataResourceResp;
import top.continew.admin.system.model.resp.data.DataRuleConditionResp;
import top.continew.admin.system.model.resp.data.DataRuleResp;
import top.continew.admin.system.model.resp.data.RoleDataFieldResp;
import top.continew.admin.system.model.resp.data.RoleDataPermissionResp;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;
import top.continew.admin.system.service.RoleDeptService;
import top.continew.admin.system.service.RoleService;
import top.continew.starter.core.util.CollUtils;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 数据规则业务实现
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Service
@RequiredArgsConstructor
public class DataRuleServiceImpl implements DataRuleService {

    private static final String OPERATOR_ENUM_KEY = "data_rule_operator_enum";

    private final DataRuleMapper baseMapper;
    private final DataRuleConditionMapper conditionMapper;
    private final RoleDataRuleMapper roleDataRuleMapper;
    private final RoleDataFieldMapper roleDataFieldMapper;
    private final DataResourceService dataResourceService;
    private final RoleService roleService;
    private final RoleDeptService roleDeptService;

    @Override
    public List<DataRuleResp> list(Long resourceId) {
        List<DataRuleDO> rules = baseMapper.lambdaQuery()
            .eq(resourceId != null, DataRuleDO::getResourceId, resourceId)
            .orderByAsc(DataRuleDO::getSort)
            .orderByAsc(DataRuleDO::getId)
            .list();
        if (CollUtil.isEmpty(rules)) {
            return Collections.emptyList();
        }
        List<DataResourceResp> resources = dataResourceService.list();
        Map<Long, DataResourceResp> resourceMap = resources.stream()
            .collect(Collectors.toMap(DataResourceResp::getId, Function.identity(), (a, b) -> a));
        Map<Long, List<DataRuleConditionDO>> conditionMap =
            this.mapConditions(CollUtils.mapToSet(rules, DataRuleDO::getId));
        return rules.stream().map(rule -> this.toResp(rule, resourceMap, conditionMap)).toList();
    }

    @Override
    public DataRuleResp get(Long id) {
        DataRuleDO rule = this.getById(id);
        DataResourceDO resource = dataResourceService.getById(rule.getResourceId());
        Map<Long, List<DataRuleConditionDO>> conditionMap = this.mapConditions(List.of(id));
        DataRuleResp resp = new DataRuleResp();
        BeanUtil.copyProperties(rule, resp);
        if (resource != null) {
            resp.setResourceKey(resource.getResourceKey());
            resp.setResourceName(resource.getName());
        }
        resp.setConditions(this.toConditionResp(conditionMap.getOrDefault(id, Collections
            .emptyList()), dataResourceService.mapFields(rule.getResourceId())));
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long create(DataRuleReq req) {
        DataResourceDO resource = this.getResource(req.getResourceId());
        this.validateNameRepeat(req, null);
        this.validateConditions(req, resource.getId());
        DataRuleDO rule = BeanUtil.toBean(req, DataRuleDO.class);
        rule.setSort(0);
        baseMapper.insert(rule);
        this.saveConditions(rule.getId(), req.getConditions());
        return rule.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(DataRuleReq req, Long id) {
        DataRuleDO oldRule = this.getById(id);
        DataResourceDO resource = this.getResource(req.getResourceId());
        this.validateNameRepeat(req, id);
        this.validateConditions(req, resource.getId());
        DataRuleDO rule = BeanUtil.toBean(req, DataRuleDO.class);
        rule.setId(id);
        rule.setSort(oldRule.getSort());
        baseMapper.updateById(rule);
        conditionMapper.lambdaUpdate().eq(DataRuleConditionDO::getRuleId, id).remove();
        this.saveConditions(id, req.getConditions());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(List<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return;
        }
        List<DataRuleDO> rules = baseMapper.selectByIds(ids);
        this.checkAllExists(ids, CollUtils.mapToSet(rules, DataRuleDO::getId),
            "system.dataRule.rulesMissing");
        conditionMapper.lambdaUpdate().in(DataRuleConditionDO::getRuleId, ids).remove();
        roleDataRuleMapper.lambdaUpdate().in(RoleDataRuleDO::getRuleId, ids).remove();
        baseMapper.deleteByIds(ids);
    }

    @Override
    public RoleDataPermissionResp getRolePermission(Long roleId) {
        RoleDO role = this.getRole(roleId);
        RoleDataPermissionResp resp = new RoleDataPermissionResp();
        resp.setDataScope(role.getDataScope());
        resp.setDeptIds(roleDeptService.listDeptIdByRoleId(roleId));
        resp.setDeptCheckStrictly(role.getDeptCheckStrictly());
        resp.setResources(dataResourceService.list());
        resp.setRules(this.list(null));
        List<RoleDataRuleDO> roleRules = roleDataRuleMapper.lambdaQuery()
            .eq(RoleDataRuleDO::getRoleId, roleId)
            .list();
        resp.setRuleIds(roleRules.stream().map(RoleDataRuleDO::getRuleId).toList());
        resp.setFields(this.listRoleFieldsResp(roleId));
        return resp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLockWithRecheck(value = RoleUserPolicyLockTargetResolver.class,
        role = RoleArgumentPolicyLockTargetResolver.class)
    public void updateRolePermission(Long roleId, RoleDataPermissionReq req) {
        roleService.updateDataScope(roleId, req.getDataScope(), req.getDeptIds(),
            req.getDeptCheckStrictly());
        List<Long> ruleIds = req.getRuleIds()
            .stream()
            .filter(ObjectUtil::isNotNull)
            .distinct()
            .toList();
        if (CollUtil.isNotEmpty(ruleIds)) {
            List<DataRuleDO> rules = baseMapper.selectByIds(ruleIds);
            this.checkAllExists(ruleIds, CollUtils.mapToSet(rules, DataRuleDO::getId),
                "system.dataRule.rulesMissing");
        }
        roleDataRuleMapper.lambdaUpdate().eq(RoleDataRuleDO::getRoleId, roleId).remove();
        this.toRoleRules(roleId, ruleIds).forEach(roleDataRuleMapper::insert);
        this.saveRoleFields(roleId, req.getFields());
    }

    @Override
    public List<DataRuleDO> listActiveRules(Long resourceId, Collection<Long> roleIds) {
        if (CollUtil.isEmpty(roleIds)) {
            return Collections.emptyList();
        }
        List<RoleDataRuleDO> roleRules = roleDataRuleMapper.lambdaQuery()
            .in(RoleDataRuleDO::getRoleId, roleIds)
            .list();
        if (CollUtil.isEmpty(roleRules)) {
            return Collections.emptyList();
        }
        Set<Long> ruleIds = CollUtils.mapToSet(roleRules, RoleDataRuleDO::getRuleId);
        return baseMapper.lambdaQuery()
            .in(DataRuleDO::getId, ruleIds)
            .eq(DataRuleDO::getResourceId, resourceId)
            .eq(DataRuleDO::getStatus, DisEnableStatusEnum.ENABLE)
            .orderByAsc(DataRuleDO::getSort)
            .list();
    }

    @Override
    public Map<Long, List<DataRuleConditionDO>> mapConditions(Collection<Long> ruleIds) {
        if (CollUtil.isEmpty(ruleIds)) {
            return Collections.emptyMap();
        }
        return conditionMapper.lambdaQuery()
            .in(DataRuleConditionDO::getRuleId, ruleIds)
            .orderByAsc(DataRuleConditionDO::getSort)
            .orderByAsc(DataRuleConditionDO::getId)
            .list()
            .stream()
            .collect(Collectors.groupingBy(DataRuleConditionDO::getRuleId));
    }

    private DataRuleDO getById(Long id) {
        DataRuleDO rule = baseMapper.selectById(id);
        AdminMessages.check(rule == null, "system.dataRule.notFound");
        return rule;
    }

    private RoleDO getRole(Long roleId) {
        RoleDO role = roleService.getById(roleId);
        AdminMessages.check(role == null, "system.role.unavailable");
        return role;
    }

    private DataResourceDO getResource(Long resourceId) {
        DataResourceDO resource = dataResourceService.getById(resourceId);
        AdminMessages.check(resource == null, "system.dataResource.notFound");
        AdminMessages.check(!DisEnableStatusEnum.ENABLE.equals(resource
            .getStatus()), "system.dataResource.disabled");
        return resource;
    }

    /**
     * 校验同一资源下规则名称是否重复。
     *
     * @param req 数据规则请求
     * @param id 排除的规则 ID
     */
    private void validateNameRepeat(DataRuleReq req, Long id) {
        boolean exists = baseMapper.lambdaQuery()
            .eq(DataRuleDO::getResourceId, req.getResourceId())
            .eq(DataRuleDO::getName, req.getName())
            .ne(id != null, DataRuleDO::getId, id)
            .exists();
        AdminMessages.check(exists, "system.dataRule.nameDuplicate", req.getName());
    }

    /**
     * 校验数据规则条件的字段、运算符与值配置。
     *
     * @param req 数据规则请求
     * @param resourceId 数据资源 ID
     */
    private void validateConditions(DataRuleReq req, Long resourceId) {
        Map<String, DataResourceFieldDO> fieldMap = dataResourceService.mapFields(resourceId);
        AdminMessages.check(CollUtil.isEmpty(req.getConditions()),
            "system.dataRule.conditionsRequired");
        for (DataRuleConditionReq condition : req.getConditions()) {
            DataResourceFieldDO field = fieldMap.get(condition.getFieldKey());
            AdminMessages.check(field == null, "system.dataRule.fieldNotFound",
                condition.getFieldKey());
            DataRuleOperatorEnum operator = condition.getOperator();
            AdminMessages.check(operator == null, "system.dataRule.operatorMissing");
            AdminMessages.check(!field.supports(operator), "system.dataRule.operatorUnsupported",
                field.getFieldName(), AdminMessages.enumLabel(OPERATOR_ENUM_KEY, operator,
                    operator.getDescription()));
            DataValueTypeEnum valueType = field.getValueType();
            AdminMessages.check(valueType == null, "system.dataRule.valueTypeMissing",
                field.getFieldName());
            AdminMessages.check(condition.getValueType() != valueType,
                "system.dataRule.valueTypeMismatch", field.getFieldName(), valueType
                    .getDescription());
            AdminMessages.check(!operator.supports(valueType),
                "system.dataRule.operatorIncompatible", field.getFieldName(), valueType
                    .getDescription(),
                AdminMessages.enumLabel(OPERATOR_ENUM_KEY, operator,
                    operator.getDescription()));
            DataValueSourceEnum valueSource = condition.getValueSource() == null
                ? DataValueSourceEnum.FIXED
                : condition.getValueSource();
            AdminMessages.check(Boolean.TRUE.equals(field.getEncrypted()) && !operator
                .supportsEncrypted(), "system.dataRule.encryptedOperatorUnsupported", field
                    .getFieldName(),
                AdminMessages.enumLabel(OPERATOR_ENUM_KEY, operator,
                    operator.getDescription()));
            AdminMessages.check(Boolean.TRUE.equals(field.getEncrypted())
                && valueSource != DataValueSourceEnum.FIXED,
                "system.dataRule.encryptedValueSourceUnsupported", field.getFieldName());
            AdminMessages.check(valueSource != DataValueSourceEnum.FIXED
                && valueType != DataValueTypeEnum.NUMBER,
                "system.dataRule.valueSourceUnsupported", field
                    .getFieldName(),
                valueType.getDescription(), valueSource.getDescription());
            boolean needsValue = valueSource == DataValueSourceEnum.FIXED && !operator
                .isValueIgnored();
            AdminMessages.check(needsValue && ObjectUtil.isEmpty(condition.getValue()),
                "system.dataRule.valueRequired");
            if (needsValue && (operator == DataRuleOperatorEnum.IN
                || operator == DataRuleOperatorEnum.NOT_IN)) {
                AdminMessages.check(this.splitValues(condition
                    .getValue()).isEmpty(), "system.dataRule.valueListRequired");
            }
        }
    }

    /**
     * 按逗号拆分并过滤空白条件值。
     *
     * @param value 逗号分隔值
     * @return 拆分后的值列表
     */
    private List<String> splitValues(String value) {
        return StrUtil.split(value, ',', true, true)
            .stream()
            .filter(StrUtil::isNotBlank)
            .toList();
    }

    /**
     * 保存数据规则条件并维护排序号。
     *
     * @param ruleId 规则 ID
     * @param conditions 数据规则条件请求列表
     */
    private void saveConditions(Long ruleId, List<DataRuleConditionReq> conditions) {
        for (int i = 0; i < conditions.size(); i++) {
            DataRuleConditionReq req = conditions.get(i);
            DataRuleConditionDO condition = BeanUtil.toBean(req, DataRuleConditionDO.class);
            condition.setRuleId(ruleId);
            condition.setSort(i);
            if (condition.getLogic() == null) {
                condition.setLogic(DataRuleLogicEnum.AND);
            }
            conditionMapper.insert(condition);
        }
    }

    /**
     * 查询角色配置的字段权限列表。
     *
     * @param roleId 角色 ID
     * @return 角色字段权限列表
     */
    private List<RoleDataFieldDO> listRoleFields(Long roleId) {
        return roleDataFieldMapper.lambdaQuery().eq(RoleDataFieldDO::getRoleId, roleId).list();
    }

    /**
     * 查询角色字段权限响应，补充资源与字段信息。
     *
     * @param roleId 角色 ID
     * @return 角色字段权限响应列表
     */
    private List<RoleDataFieldResp> listRoleFieldsResp(Long roleId) {
        List<DataResourceResp> resources = dataResourceService.list();
        Map<Long, DataResourceFieldDO> fieldMap = resources.stream()
            .flatMap(resource -> resource.getFields().stream())
            .collect(Collectors.toMap(DataResourceFieldResp::getId, field -> {
                DataResourceFieldDO entity = new DataResourceFieldDO();
                entity.setId(field.getId());
                entity.setFieldKey(field.getFieldKey());
                entity.setFieldName(field.getFieldName());
                entity.setWritable(field.getWritable());
                entity.setMaskType(field.getMaskType());
                return entity;
            }, (a, b) -> a));
        Map<Long, RoleDataFieldDO> roleFieldMap = this.listRoleFields(roleId)
            .stream()
            .collect(Collectors.toMap(RoleDataFieldDO::getResourceFieldId, Function.identity(),
                (a, b) -> a));
        return fieldMap.values().stream().map(field -> {
            RoleDataFieldResp resp = new RoleDataFieldResp();
            resp.setResourceFieldId(field.getId());
            resp.setFieldKey(field.getFieldKey());
            resp.setFieldName(field.getFieldName());
            resp.setMaskType(field.getMaskType());
            boolean writable = Boolean.TRUE.equals(field.getWritable());
            resp.setWritable(writable);
            RoleDataFieldDO roleField = roleFieldMap.get(field.getId());
            DataFieldAccessEnum access = roleField == null ? null : roleField.getAccess();
            if (access == null) {
                if (writable) {
                    access = DataFieldAccessEnum.READ_WRITE;
                } else {
                    access = DataFieldAccessEnum.READ_ONLY;
                }
            }
            if (!writable && access == DataFieldAccessEnum.READ_WRITE) {
                access = DataFieldAccessEnum.READ_ONLY;
            }
            resp.setAccess(access);
            return resp;
        }).toList();
    }

    /**
     * 保存角色字段权限，空列表时清空现有配置。
     *
     * @param roleId 角色 ID
     * @param fields 角色字段权限请求列表
     */
    private void saveRoleFields(Long roleId, List<RoleDataFieldReq> fields) {
        if (CollUtil.isEmpty(fields)) {
            roleDataFieldMapper.lambdaUpdate().eq(RoleDataFieldDO::getRoleId, roleId).remove();
            return;
        }
        Set<Long> fieldIds = fields.stream()
            .map(RoleDataFieldReq::getResourceFieldId)
            .collect(Collectors.toCollection(LinkedHashSet::new));
        List<DataResourceFieldDO> existingFields = dataResourceService.listFieldsByIds(fieldIds);
        this.checkAllExists(fieldIds, CollUtils
            .mapToSet(existingFields, DataResourceFieldDO::getId), "system.dataRule.fieldsMissing");
        Map<Long, DataResourceFieldDO> fieldMap = existingFields.stream()
            .collect(
                Collectors.toMap(DataResourceFieldDO::getId, Function.identity(), (a, b) -> a));
        fields.forEach(req -> {
            DataResourceFieldDO field = fieldMap.get(req.getResourceFieldId());
            AdminMessages.check(field == null, "system.dataRule.fieldsMissing",
                req.getResourceFieldId());
            boolean writable = Boolean.TRUE.equals(field.getWritable());
            AdminMessages.check(!writable && req.getAccess() == DataFieldAccessEnum.READ_WRITE,
                "system.dataRule.nonWritableAccess", field.getFieldName());
        });
        roleDataFieldMapper.lambdaUpdate().eq(RoleDataFieldDO::getRoleId, roleId).remove();
        fields.forEach(req -> {
            RoleDataFieldDO roleField = new RoleDataFieldDO();
            roleField.setRoleId(roleId);
            roleField.setResourceFieldId(req.getResourceFieldId());
            roleField.setAccess(req.getAccess());
            roleDataFieldMapper.insert(roleField);
        });
    }

    /**
     * 将规则 ID 转换为角色规则关联实体列表。
     *
     * @param roleId 角色 ID
     * @param ruleIds 规则 ID 列表
     * @return 角色规则关联列表
     */
    private List<RoleDataRuleDO> toRoleRules(Long roleId, List<Long> ruleIds) {
        return ruleIds.stream().map(ruleId -> {
            RoleDataRuleDO roleRule = new RoleDataRuleDO();
            roleRule.setRoleId(roleId);
            roleRule.setRuleId(ruleId);
            return roleRule;
        }).toList();
    }

    /**
     * 将规则实体转换为响应并补全资源与条件信息。
     *
     * @param rule 数据规则实体
     * @param resourceMap 按资源 ID 映射的资源信息
     * @param conditionMap 按规则 ID 分组的条件映射
     * @return 数据规则响应
     */
    private DataRuleResp toResp(DataRuleDO rule,
        Map<Long, DataResourceResp> resourceMap,
        Map<Long, List<DataRuleConditionDO>> conditionMap) {
        DataRuleResp resp = BeanUtil.toBean(rule, DataRuleResp.class);
        DataResourceResp resource = resourceMap.get(rule.getResourceId());
        if (resource != null) {
            resp.setResourceKey(resource.getResourceKey());
            resp.setResourceName(resource.getName());
        }
        resp.setConditions(this.toConditionResp(conditionMap.getOrDefault(rule.getId(), Collections
            .emptyList()), dataResourceService.mapFields(rule.getResourceId())));
        return resp;
    }

    /**
     * 将规则条件实体转换为响应并补全字段名称。
     *
     * @param conditions 规则条件列表
     * @param fieldMap 按字段标识映射的字段定义
     * @return 规则条件响应列表
     */
    private List<DataRuleConditionResp> toConditionResp(List<DataRuleConditionDO> conditions,
        Map<String, DataResourceFieldDO> fieldMap) {
        return conditions.stream().map(condition -> {
            DataRuleConditionResp resp = BeanUtil.toBean(condition, DataRuleConditionResp.class);
            DataResourceFieldDO field = fieldMap.get(condition.getFieldKey());
            resp.setFieldName(field == null ? condition.getFieldKey() : field.getFieldName());
            return resp;
        }).toList();
    }

    /**
     * 校验期望集合是否全部存在于实际集合，否则按消息键拒绝。
     *
     * @param expected 期望存在的 ID 集合
     * @param actual 实际存在的 ID 集合
     * @param key 缺失提示消息键
     */
    private void checkAllExists(Collection<Long> expected, Collection<Long> actual, String key) {
        Collection<Long> missing = CollUtil.subtract(expected, actual);
        AdminMessages.check(!missing.isEmpty(), key, CollUtil.join(missing, ","));
    }
}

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

package top.continew.admin.system.config;

import cn.dev33.satoken.exception.SaTokenException;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.handler.DataPermissionHandler;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.context.RoleContext;
import top.continew.admin.common.context.UserContext;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.enums.DataScopeEnum;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.model.entity.data.DataResourceDO;
import top.continew.admin.system.model.entity.data.DataRuleConditionDO;
import top.continew.admin.system.model.entity.data.DataRuleDO;
import top.continew.admin.system.service.DataResourceService;
import top.continew.admin.system.service.DataRuleService;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.datapermission.handler.DefaultDataPermissionHandler;
import top.continew.starter.extension.datapermission.provider.DataPermissionUserDataProvider;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * 数据权限处理器
 *
 * <p>在 Starter 默认角色数据范围之外，叠加数据规则资源上的角色自定义规则。普通用户的角色数据
 * 范围与自定义规则取并集；租户管理员在资源未豁免时只应用自定义规则；超级管理员不受限制。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
public class AdminDataPermissionHandler implements DataPermissionHandler {

    private final DefaultDataPermissionHandler defaultHandler;
    private final DataResourceService dataResourceService;
    private final DataRuleService dataRuleService;
    private final DataRuleSqlBuilder dataRuleSqlBuilder;
    private final Map<String, Optional<DataScopeResource>> annotationCache =
        new ConcurrentHashMap<>();

    public AdminDataPermissionHandler(DataPermissionUserDataProvider userDataProvider,
        DataResourceService dataResourceService,
        DataRuleService dataRuleService,
        DataRuleSqlBuilder dataRuleSqlBuilder) {
        this.defaultHandler = new DefaultDataPermissionHandler(userDataProvider);
        this.dataResourceService = dataResourceService;
        this.dataRuleService = dataRuleService;
        this.dataRuleSqlBuilder = dataRuleSqlBuilder;
    }

    @Override
    public Expression getSqlSegment(Expression where, String mappedStatementId) {
        DataScopeResource annotation = this.findAnnotation(mappedStatementId);
        if (annotation == null) {
            return defaultHandler.getSqlSegment(where, mappedStatementId);
        }
        // 登录、刷新令牌等场景会在未建立登录态时读取用户，此时不叠加数据范围条件
        UserContext userContext = this.currentUserContext();
        if (userContext == null || userContext.isSuperAdmin()) {
            return where;
        }
        DataResourceDO resource = dataResourceService.getByKey(annotation.value());
        if (resource == null) {
            return defaultHandler.getSqlSegment(where, mappedStatementId);
        }
        boolean tenantAdmin = userContext.isTenantAdmin();
        if (tenantAdmin && Boolean.TRUE.equals(resource.getAdminExempt())) {
            return where;
        }
        Set<Long> roleIds = userContext.getRoles()
            .stream()
            .map(RoleContext::getId)
            .collect(Collectors.toSet());
        List<DataRuleDO> rules = dataRuleService.listActiveRules(resource.getId(), roleIds);
        if (CollUtil.isEmpty(rules)) {
            if (tenantAdmin) {
                return this.and(where, this.parse("1 = 0"));
            }
            return defaultHandler.getSqlSegment(where, mappedStatementId);
        }
        Map<Long, List<DataRuleConditionDO>> conditionMap =
            dataRuleService.mapConditions(rules.stream().map(DataRuleDO::getId).toList());
        String ruleSql = dataRuleSqlBuilder.build(resource.getId(), annotation
            .tableAlias(), rules, conditionMap);
        Expression ruleExpression = this.parse("(" + ruleSql + ")");
        if (tenantAdmin) {
            return this.and(where, ruleExpression);
        }
        if (this.hasAllDataScope(userContext)) {
            return where;
        }
        Expression legacyExpression = defaultHandler.getSqlSegment(null, mappedStatementId);
        if (legacyExpression == null) {
            return this.and(where, ruleExpression);
        }
        Expression union = new OrExpression(this.parenthesized(legacyExpression), this
            .parenthesized(ruleExpression));
        return this.and(where, union);
    }

    private UserContext currentUserContext() {
        try {
            if (!StpUtil.isLogin()) {
                return null;
            }
            return UserContextHolder.getContext();
        } catch (SaTokenException e) {
            return null;
        }
    }

    private boolean hasAllDataScope(UserContext userContext) {
        return userContext.getRoles()
            .stream()
            .map(RoleContext::getDataScope)
            .anyMatch(DataScopeEnum.ALL::equals);
    }

    private Expression and(Expression where, Expression filter) {
        if (where == null) {
            return filter;
        }
        return new AndExpression(where, this.parenthesized(filter));
    }

    private Expression parenthesized(Expression expression) {
        return new ParenthesedExpressionList<Expression>(expression);
    }

    private Expression parse(String sql) {
        try {
            return CCJSqlParserUtil.parseCondExpression(sql);
        } catch (JSQLParserException e) {
            throw new DataPermissionException(AdminMessages.text("system.dataRule.buildFailed"), e);
        }
    }

    private DataScopeResource findAnnotation(String mappedStatementId) {
        return annotationCache.computeIfAbsent(mappedStatementId, this::loadAnnotation)
            .orElse(null);
    }

    private Optional<DataScopeResource> loadAnnotation(String mappedStatementId) {
        int lastDot = mappedStatementId.lastIndexOf('.');
        if (lastDot < 0) {
            return Optional.empty();
        }
        String className = mappedStatementId.substring(0, lastDot);
        String methodName = mappedStatementId.substring(lastDot + 1);
        try {
            Class<?> mapperClass = Class.forName(className);
            for (var method : mapperClass.getMethods()) {
                if (method.getName().equals(methodName)) {
                    DataScopeResource annotation = method.getAnnotation(DataScopeResource.class);
                    if (annotation != null) {
                        return Optional.of(annotation);
                    }
                }
            }
            return Optional.empty();
        } catch (ClassNotFoundException e) {
            return Optional.empty();
        }
    }
}

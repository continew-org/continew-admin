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

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.exception.SaTokenException;
import cn.dev33.satoken.sign.template.SaSignTemplate;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.handler.DataPermissionHandler;
import net.sf.jsqlparser.JSQLParserException;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.operators.conditional.AndExpression;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.ParenthesedExpressionList;
import net.sf.jsqlparser.parser.CCJSqlParserUtil;
import top.continew.admin.common.annotation.DataScopeResource;
import top.continew.admin.common.constant.DataResourceConstants;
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
import top.continew.starter.extension.datapermission.enums.DataScope;
import top.continew.starter.extension.datapermission.exception.DataPermissionException;
import top.continew.starter.extension.datapermission.handler.DefaultDataPermissionHandler;
import top.continew.starter.extension.datapermission.model.RoleData;
import top.continew.starter.extension.datapermission.model.UserData;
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

    private static final String CONTEXT_MISSING = "system.dataPermission.contextMissing";

    private final DefaultDataPermissionHandler defaultHandler;
    private final DefaultDataPermissionHandler deptHandler;
    private final DataResourceService dataResourceService;
    private final DataRuleService dataRuleService;
    private final DataRuleSqlBuilder dataRuleSqlBuilder;
    private final Map<String, Optional<DataScopeResource>> annotationCache =
        new ConcurrentHashMap<>();

    /**
     * 创建数据权限处理器并构建默认与部门数据权限委派。
     *
     * @param userDataProvider 数据权限用户数据提供者
     * @param dataResourceService 数据资源服务
     * @param dataRuleService 数据规则服务
     * @param dataRuleSqlBuilder 数据规则 SQL 构造器
     */
    public AdminDataPermissionHandler(DataPermissionUserDataProvider userDataProvider,
        DataResourceService dataResourceService,
        DataRuleService dataRuleService,
        DataRuleSqlBuilder dataRuleSqlBuilder) {
        this.defaultHandler = new DefaultDataPermissionHandler(userDataProvider);
        // 部门资源复用 Starter 条件构造，仅将 SELF 映射为 DEPT：部门表以自身 id 作为组织列，
        // SELF 与 DEPT 均指向当前主体所属部门。其余资源保持 Starter 原契约。
        this.deptHandler =
            new DefaultDataPermissionHandler(new DeptSelfScopeProvider(userDataProvider));
        this.dataResourceService = dataResourceService;
        this.dataRuleService = dataRuleService;
        this.dataRuleSqlBuilder = dataRuleSqlBuilder;
    }

    @Override
    public Expression getSqlSegment(Expression where, String mappedStatementId) {
        if (this.isSignedRequest()) {
            // 签名请求无登录用户上下文，放行由签名入口校验的 Open API 调用
            return where;
        }
        DataScopeResource annotation = this.findAnnotation(mappedStatementId);
        if (annotation == null) {
            return defaultHandler.getSqlSegment(where, mappedStatementId);
        }
        UserContext userContext = this.requireUserContext();
        if (userContext.isSuperAdmin()) {
            return where;
        }
        this.requireRoles(userContext);
        DataResourceDO resource = dataResourceService.getByKey(annotation.value());
        if (resource == null) {
            throw this.failure("system.dataResource.unavailable", annotation.value());
        }
        if (CollUtil.isEmpty(userContext.getRoles())) {
            return this.and(where, this.denyAll());
        }
        if (userContext.isTenantAdmin()) {
            return this.tenantAdminSegment(where, annotation, resource, userContext);
        }
        if (DataResourceConstants.DEPT.equals(annotation.value())) {
            // 普通主体的部门资源即使为 ALL 也必须具备有效所属部门，避免缺组织上下文推导全租户
            AdminMessages.check(userContext.getDeptId() == null, CONTEXT_MISSING);
        }
        if (this.hasAllDataScope(userContext)) {
            return where;
        }
        return this.unionSegment(where, annotation, resource, userContext, mappedStatementId);
    }

    /**
     * 构建租户管理员的规则条件，资源未豁免且无有效规则时拒绝全部
     *
     * @param where       原查询条件
     * @param annotation  数据资源注解
     * @param resource    数据资源
     * @param userContext 用户上下文
     * @return 过滤后的查询条件
     */
    private Expression tenantAdminSegment(Expression where,
        DataScopeResource annotation,
        DataResourceDO resource,
        UserContext userContext) {
        if (Boolean.TRUE.equals(resource.getAdminExempt())) {
            return where;
        }
        List<DataRuleDO> rules = this.activeRules(resource, userContext);
        if (CollUtil.isEmpty(rules)) {
            return this.and(where, this.denyAll());
        }
        return this.and(where, this.ruleExpression(annotation, resource, rules));
    }

    /**
     * 合并旧版角色范围与新数据规则，任一命中即可见
     *
     * @param where             原查询条件
     * @param annotation        数据资源注解
     * @param resource          数据资源
     * @param userContext       用户上下文
     * @param mappedStatementId Mapper 方法标识
     * @return 过滤后的查询条件
     */
    private Expression unionSegment(Expression where,
        DataScopeResource annotation,
        DataResourceDO resource,
        UserContext userContext,
        String mappedStatementId) {
        List<DataRuleDO> rules = this.activeRules(resource, userContext);
        Expression legacyExpression = this.legacyScopeExpression(annotation, userContext,
            mappedStatementId);
        if (CollUtil.isEmpty(rules)) {
            return this.and(where, legacyExpression == null ? this.denyAll() : legacyExpression);
        }
        Expression ruleExpression = this.ruleExpression(annotation, resource, rules);
        if (legacyExpression == null) {
            return this.and(where, ruleExpression);
        }
        Expression union = new OrExpression(this.parenthesized(legacyExpression), this
            .parenthesized(ruleExpression));
        return this.and(where, union);
    }

    /**
     * 查询当前用户角色命中的有效规则
     *
     * @param resource    数据资源
     * @param userContext 用户上下文
     * @return 有效规则列表
     */
    private List<DataRuleDO> activeRules(DataResourceDO resource, UserContext userContext) {
        Set<Long> roleIds = userContext.getRoles()
            .stream()
            .map(RoleContext::getId)
            .collect(Collectors.toSet());
        return dataRuleService.listActiveRules(resource.getId(), roleIds);
    }

    /**
     * 判断当前请求是否为开放接口签名请求
     *
     * @return 携带 sign 参数时返回 true，非 Web 上下文返回 false
     */
    private boolean isSignedRequest() {
        try {
            SaRequest request = SaHolder.getRequest();
            return request != null && request.getParamNames()
                .stream()
                .anyMatch(SaSignTemplate.sign::equals);
        } catch (SaTokenException e) {
            return false;
        }
    }

    /**
     * 获取并校验登录用户上下文，缺失时失败关闭
     *
     * @return 用户上下文
     * @throws DataPermissionException 未登录或上下文缺失时抛出
     */
    private UserContext requireUserContext() {
        boolean login;
        try {
            login = StpUtil.isLogin();
        } catch (SaTokenException e) {
            throw this.failure("system.dataPermission.loginRequired");
        }
        if (!login) {
            throw this.failure("system.dataPermission.loginRequired");
        }
        UserContext userContext;
        try {
            userContext = UserContextHolder.getContext();
        } catch (SaTokenException e) {
            throw this.failure(CONTEXT_MISSING);
        }
        if (userContext == null || userContext.getId() == null) {
            throw this.failure(CONTEXT_MISSING);
        }
        return userContext;
    }

    /**
     * 校验角色上下文完整，角色或数据范围缺失时失败关闭
     *
     * @param userContext 用户上下文
     * @throws DataPermissionException 角色上下文不完整时抛出
     */
    private void requireRoles(UserContext userContext) {
        if (userContext.getRoles() == null || userContext.getRoles()
            .stream()
            .anyMatch(role -> role == null || role.getDataScope() == null)) {
            throw this.failure(CONTEXT_MISSING);
        }
    }

    /**
     * 将数据规则构建为带括号的 SQL 条件表达式
     *
     * @param annotation 数据资源注解
     * @param resource   数据资源
     * @param rules      有效规则
     * @return 规则条件表达式
     */
    private Expression ruleExpression(DataScopeResource annotation,
        DataResourceDO resource,
        List<DataRuleDO> rules) {
        Map<Long, List<DataRuleConditionDO>> conditionMap =
            dataRuleService.mapConditions(rules.stream().map(DataRuleDO::getId).toList());
        String ruleSql = dataRuleSqlBuilder.build(resource.getId(), annotation
            .tableAlias(), rules, conditionMap);
        return this.parse("(" + ruleSql + ")");
    }

    /**
     * 构建恒假条件用于失败关闭
     *
     * @return 恒假条件表达式
     */
    private Expression denyAll() {
        return this.parse("1 = 0");
    }

    /**
     * 创建数据权限业务异常
     *
     * @param key  消息键
     * @param args 消息参数
     * @return 数据权限业务异常
     */
    private DataPermissionException failure(String key, Object... args) {
        return new DataPermissionException(AdminMessages.text(key, args));
    }

    /**
     * 判断用户任一角色是否拥有全部数据权限。
     *
     * @param userContext 用户上下文
     * @return 是否拥有全部数据范围
     */
    private boolean hasAllDataScope(UserContext userContext) {
        return userContext.getRoles()
            .stream()
            .map(RoleContext::getDataScope)
            .anyMatch(DataScopeEnum.ALL::equals);
    }

    /**
     * 合并原始条件与过滤表达式，过滤表达式自动加括号。
     *
     * @param where 原始 SQL 条件表达式
     * @param filter 过滤表达式
     * @return 合并后的 SQL 表达式
     */
    private Expression and(Expression where, Expression filter) {
        if (where == null) {
            return filter;
        }
        return new AndExpression(where, this.parenthesized(filter));
    }

    /**
     * 将表达式包装为带括号的表达式列表。
     *
     * @param expression SQL 表达式
     * @return 括号包裹后的表达式
     */
    private Expression parenthesized(Expression expression) {
        return new ParenthesedExpressionList<Expression>(expression);
    }

    /**
     * 解析 SQL 条件表达式，解析失败时抛出数据权限异常。
     *
     * @param sql SQL 语句
     * @return 解析后的表达式
     */
    private Expression parse(String sql) {
        try {
            return CCJSqlParserUtil.parseCondExpression(sql);
        } catch (JSQLParserException e) {
            throw new DataPermissionException(AdminMessages.text("system.dataRule.buildFailed"), e);
        }
    }

    /**
     * 查询映射语句对应的数据权限注解，结果会被缓存。
     *
     * @param mappedStatementId MyBatis 映射语句标识
     * @return 数据范围资源，不存在时为 null
     */
    private DataScopeResource findAnnotation(String mappedStatementId) {
        return annotationCache.computeIfAbsent(mappedStatementId, this::loadAnnotation)
            .orElse(null);
    }

    /**
     * 根据旧版数据范围注解生成 SQL 表达式，部门资源支持自定义规则叠加。
     *
     * @param annotation 数据权限注解
     * @param userContext 用户上下文
     * @param mappedStatementId MyBatis 映射语句标识
     * @return SQL 过滤表达式
     */
    private Expression legacyScopeExpression(DataScopeResource annotation,
        UserContext userContext,
        String mappedStatementId) {
        if (!DataResourceConstants.DEPT.equals(annotation.value())) {
            return defaultHandler.getSqlSegment(null, mappedStatementId);
        }
        boolean hasCustom = userContext.getRoles()
            .stream()
            .anyMatch(role -> DataScopeEnum.CUSTOM.equals(role.getDataScope()));
        boolean hasOther = userContext.getRoles()
            .stream()
            .anyMatch(role -> !DataScopeEnum.CUSTOM.equals(role.getDataScope()));
        // Starter 的 CUSTOM 复用 deptId 作为子查询列，部门表需要外层 id 与子查询 dept_id，
        // 因此仅对部门资源的 CUSTOM 单独构造，其余范围仍由 Starter 生成
        Expression starter = hasOther ? deptHandler.getSqlSegment(null, mappedStatementId) : null;
        if (!hasCustom) {
            return starter;
        }
        Expression custom = this.customDeptExpression(annotation, userContext);
        if (starter == null) {
            return custom;
        }
        return new OrExpression(this.parenthesized(starter), this.parenthesized(custom));
    }

    /**
     * 生成部门字段的自定义角色数据规则表达式。
     *
     * @param annotation 数据权限注解
     * @param userContext 用户上下文
     * @return SQL 过滤表达式
     */
    private Expression customDeptExpression(DataScopeResource annotation,
        UserContext userContext) {
        String roleIds = userContext.getRoles()
            .stream()
            .filter(role -> DataScopeEnum.CUSTOM.equals(role.getDataScope()))
            .map(role -> String.valueOf(role.getId()))
            .collect(Collectors.joining(","));
        String idColumn = StrUtil.isBlank(annotation.tableAlias()) ? "id"
            : annotation.tableAlias() + ".id";
        return this.parse(idColumn
            + " IN (SELECT dept_id FROM sys_role_dept WHERE role_id IN (" + roleIds + "))");
    }

    /**
     * 通过反射加载映射方法上的数据权限注解。
     *
     * @param mappedStatementId MyBatis 映射语句标识
     * @return 数据范围资源可选值
     */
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

    /**
     * 部门资源专用的用户数据包装：将 SELF 映射为 DEPT 后交给 Starter 构造条件
     *
     * <p>部门表以自身 id 作为组织列，按创建人过滤的 SELF 语义在此不适用，
     * 故 SELF 与 DEPT 统一指向当前主体所属部门。其余数据范围保持原值。</p>
     */
    private static final class DeptSelfScopeProvider implements DataPermissionUserDataProvider {

        private final DataPermissionUserDataProvider delegate;

        /**
         * 创建部门自身数据范围提供器并保存被委托提供者。
         *
         * @param delegate 被委托的数据权限提供者
         */
        private DeptSelfScopeProvider(DataPermissionUserDataProvider delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean isFilter() {
            return delegate.isFilter();
        }

        @Override
        public UserData getUserData() {
            UserData source = delegate.getUserData();
            if (source == null || source.getRoles() == null) {
                return source;
            }
            UserData mapped = new UserData();
            mapped.setUserId(source.getUserId());
            mapped.setDeptId(source.getDeptId());
            mapped.setRoles(source.getRoles()
                .stream()
                // CUSTOM 由 customDeptExpression 按 dept_id 构造，Starter 在这里只处理其余范围
                .filter(role -> !DataScope.CUSTOM.equals(role.getDataScope()))
                .map(role -> new RoleData(role.getRoleId(),
                    DataScope.SELF.equals(role.getDataScope())
                        ? DataScope.DEPT
                        : role.getDataScope()))
                .collect(Collectors.toSet()));
            return mapped;
        }
    }
}

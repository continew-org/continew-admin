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

package top.continew.admin.auth.support;

import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTarget;
import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;
import top.continew.starter.auth.refresh.token.exception.RefreshTokenException;
import top.continew.starter.auth.refresh.token.support.AuthPolicyLock;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * 认证策略写锁（锁后复核目标集合）切面
 *
 * <p>菜单级锁、角色级锁依次固定在用户等认证策略锁之前获取并逆序释放；全部目标在持锁后均重新
 * 解析，出现新增目标时整体释放并重试，避免变更作用到未加锁的新菜单、新角色或新成员。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class AuthPolicyWriteLockWithRecheckAspect {

    private static final int MAX_ATTEMPTS = 8;
    private static final long LOCK_WAIT_TIMEOUT_MILLIS = 5000L;

    private final ApplicationContext applicationContext;
    private final MenuPolicyLockManager menuPolicyLockManager;
    private final RolePolicyLockManager rolePolicyLockManager;
    private final AuthPolicyLockManager authPolicyLockManager;
    private final LongSupplier nanoClock;

    /**
     * 使用系统纳秒时钟创建认证策略写锁重检切面。
     *
     * @param applicationContext Spring 应用上下文
     * @param menuPolicyLockManager 菜单策略写锁管理器
     * @param rolePolicyLockManager 角色策略写锁管理器
     * @param authPolicyLockManager 认证策略写锁管理器
     */
    @Autowired
    public AuthPolicyWriteLockWithRecheckAspect(ApplicationContext applicationContext,
        MenuPolicyLockManager menuPolicyLockManager,
        RolePolicyLockManager rolePolicyLockManager,
        AuthPolicyLockManager authPolicyLockManager) {
        this(applicationContext, menuPolicyLockManager, rolePolicyLockManager,
            authPolicyLockManager, System::nanoTime);
    }

    /**
     * 创建认证策略写锁重检切面并注入时钟。
     *
     * @param applicationContext Spring 应用上下文
     * @param menuPolicyLockManager 菜单策略写锁管理器
     * @param rolePolicyLockManager 角色策略写锁管理器
     * @param authPolicyLockManager 认证策略写锁管理器
     * @param nanoClock 纳秒时钟
     */
    AuthPolicyWriteLockWithRecheckAspect(ApplicationContext applicationContext,
        MenuPolicyLockManager menuPolicyLockManager,
        RolePolicyLockManager rolePolicyLockManager,
        AuthPolicyLockManager authPolicyLockManager,
        LongSupplier nanoClock) {
        this.applicationContext = applicationContext;
        this.menuPolicyLockManager = menuPolicyLockManager;
        this.rolePolicyLockManager = rolePolicyLockManager;
        this.authPolicyLockManager = authPolicyLockManager;
        this.nanoClock = nanoClock;
    }

    /**
     * 在事务外锁定当前策略目标，持锁复核目标集合后执行原方法
     *
     * @param joinPoint
     *            连接点
     * @return 原方法返回值
     * @throws Throwable
     *             原方法或锁获取失败时抛出
     */
    @Around("@annotation(top.continew.admin.auth.support.AuthPolicyWriteLockWithRecheck)")
    public Object execute(ProceedingJoinPoint joinPoint) throws Throwable {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("认证策略变更必须在数据库事务外发起");
        }
        AuthPolicyWriteLockWithRecheck annotation = this.getAnnotation(joinPoint);
        if (annotation == null) {
            throw new IllegalStateException("认证策略写锁声明缺失");
        }
        AuthPolicyLockTargetResolver resolver =
            applicationContext.getBean(annotation.value());
        RolePolicyLockTargetResolver roleResolver =
            applicationContext.getBean(annotation.role());
        MenuPolicyLockTargetResolver menuResolver =
            applicationContext.getBean(annotation.menu());
        Object[] args = joinPoint.getArgs();
        LockTargets targets = this.resolveTargets(menuResolver, roleResolver, resolver, args);
        long deadlineNanos =
            nanoClock.getAsLong() + TimeUnit.MILLISECONDS.toNanos(LOCK_WAIT_TIMEOUT_MILLIS);
        List<AuthPolicyLock> menuLocks = List.of();
        List<AuthPolicyLock> roleLocks = List.of();
        List<AuthPolicyLock> policyLocks = List.of();
        try {
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                menuLocks = this.acquireMenus(targets.menuIds(), deadlineNanos);
                roleLocks = this.acquireRoles(targets.roleIds(), deadlineNanos);
                policyLocks = this.acquire(targets.policyTargets(), deadlineNanos);
                LockTargets current =
                    this.resolveTargets(menuResolver, roleResolver, resolver, args);
                boolean targetChangedDuringProceed = false;
                if (targets.covers(current)) {
                    try {
                        return this.proceed(joinPoint, targets);
                    } catch (AuthPolicyWriteLockContext.AuthPolicyWriteLockTargetChangedException e) {
                        targetChangedDuringProceed = true;
                    }
                }
                this.release(policyLocks);
                this.release(roleLocks);
                this.release(menuLocks);
                policyLocks = List.of();
                roleLocks = List.of();
                menuLocks = List.of();
                if (targetChangedDuringProceed && attempt == MAX_ATTEMPTS - 1) {
                    throw RefreshTokenException.tooManyRequests("认证策略目标持续变化，请稍后重试");
                }
                targets = targetChangedDuringProceed
                    ? this.resolveTargets(menuResolver, roleResolver, resolver, args)
                    : current;
            }
            throw RefreshTokenException.tooManyRequests("认证策略目标持续变化，请稍后重试");
        } finally {
            this.release(policyLocks);
            this.release(roleLocks);
            this.release(menuLocks);
        }
    }

    /**
     * 在写锁上下文中执行目标方法，结束后清理上下文。
     *
     * @param joinPoint 切点连接点
     * @param targets 锁目标集合
     * @return 目标方法返回值
     * @throws Throwable 目标方法抛出异常或错误时原样抛出
     */
    private Object proceed(ProceedingJoinPoint joinPoint, LockTargets targets) throws Throwable {
        AuthPolicyWriteLockContext.set(targets.menuIds(), targets.roleIds(),
            targets.policyTargets());
        try {
            return joinPoint.proceed();
        } finally {
            AuthPolicyWriteLockContext.clear();
        }
    }

    /**
     * 解析目标方法的菜单、角色与策略锁目标并规范化。
     *
     * @param menuResolver 菜单策略锁目标解析器
     * @param roleResolver 角色策略锁目标解析器
     * @param resolver 认证策略锁目标解析器
     * @param args 拦截器方法参数
     * @return 规范化后的锁目标集合
     */
    private LockTargets resolveTargets(MenuPolicyLockTargetResolver menuResolver,
        RolePolicyLockTargetResolver roleResolver,
        AuthPolicyLockTargetResolver resolver,
        Object[] args) {
        List<Long> menuIds = normalizeIds(menuResolver.resolve(args));
        Collection<Long> resolvedRoleIds =
            roleResolver instanceof MenuAwareRolePolicyLockTargetResolver menuAware
                ? menuAware.resolve(args, menuIds)
                : roleResolver.resolve(args);
        List<Long> roleIds = normalizeIds(resolvedRoleIds);
        List<AuthPolicyLockTarget> policyTargets = normalize(resolver.resolve(args));
        return new LockTargets(menuIds, roleIds, policyTargets);
    }

    private AuthPolicyWriteLockWithRecheck getAnnotation(ProceedingJoinPoint joinPoint) {
        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        Method method = AopUtils.getMostSpecificMethod(signature.getMethod(),
            joinPoint.getTarget().getClass());
        Annotation annotation =
            AnnotationUtils.findAnnotation(method, AuthPolicyWriteLockWithRecheck.class);
        return annotation instanceof AuthPolicyWriteLockWithRecheck lockAnnotation
            ? lockAnnotation
            : null;
    }

    /**
     * 去重、排序并过滤空的认证策略锁目标。
     *
     * @param targets 目标集合
     * @return 规范化后的目标列表
     */
    private static List<AuthPolicyLockTarget> normalize(Collection<AuthPolicyLockTarget> targets) {
        if (targets == null) {
            return List.of();
        }
        return targets.stream()
            .filter(Objects::nonNull)
            .filter(target -> target.key() != null && !target.key().isBlank())
            .distinct()
            .sorted(Comparator.comparing(AuthPolicyLockTarget::type)
                .thenComparing(AuthPolicyLockTarget::key))
            .toList();
    }

    /**
     * 去重排序并过滤空的 ID 列表。
     *
     * @param ids 记录 ID 集合
     * @return 规范化后的 ID 列表
     */
    private static List<Long> normalizeIds(Collection<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
    }

    /**
     * 按菜单 ID 顺序获取认证策略写锁，失败时释放已持有锁。
     *
     * @param menuIds 菜单 ID 集合
     * @param deadlineNanos 等待截止时间的纳秒时间戳
     * @return 已获取的锁列表
     */
    private List<AuthPolicyLock> acquireMenus(List<Long> menuIds, long deadlineNanos) {
        List<AuthPolicyLock> locks = new ArrayList<>(menuIds.size());
        try {
            for (Long menuId : menuIds) {
                locks.add(menuPolicyLockManager.lock(menuId,
                    this.remainingWaitMillis(deadlineNanos)));
            }
            return locks;
        } catch (RuntimeException e) {
            this.release(locks);
            throw e;
        }
    }

    /**
     * 按角色 ID 顺序获取认证策略写锁，失败时释放已持有锁。
     *
     * @param roleIds 角色 ID 集合
     * @param deadlineNanos 等待截止时间的纳秒时间戳
     * @return 已获取的锁列表
     */
    private List<AuthPolicyLock> acquireRoles(List<Long> roleIds, long deadlineNanos) {
        List<AuthPolicyLock> locks = new ArrayList<>(roleIds.size());
        try {
            for (Long roleId : roleIds) {
                locks.add(rolePolicyLockManager.lock(roleId,
                    this.remainingWaitMillis(deadlineNanos)));
            }
            return locks;
        } catch (RuntimeException e) {
            this.release(locks);
            throw e;
        }
    }

    /**
     * 按目标顺序获取认证策略写锁，失败时释放已持有锁。
     *
     * @param targets 目标集合
     * @param deadlineNanos 等待截止时间的纳秒时间戳
     * @return 已获取的锁列表
     */
    private List<AuthPolicyLock> acquire(List<AuthPolicyLockTarget> targets,
        long deadlineNanos) {
        List<AuthPolicyLock> locks = new ArrayList<>(targets.size());
        try {
            for (AuthPolicyLockTarget target : targets) {
                locks.add(this.lock(target, this.remainingWaitMillis(deadlineNanos)));
            }
            return locks;
        } catch (RuntimeException e) {
            this.release(locks);
            throw e;
        }
    }

    /**
     * 计算距离截止时间的剩余等待毫秒数，超时抛出限流异常。
     *
     * @param deadlineNanos 等待截止时间的纳秒时间戳
     * @return 剩余等待毫秒数
     */
    private long remainingWaitMillis(long deadlineNanos) {
        long remaining = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - nanoClock.getAsLong());
        if (remaining <= 0) {
            throw RefreshTokenException.tooManyRequests("获取认证策略写锁超时，请稍后重试");
        }
        return remaining;
    }

    /**
     * 根据目标类型获取对应的认证策略写锁。
     *
     * @param target 认证策略锁目标
     * @param waitMillis 等待毫秒数
     * @return 认证策略写锁
     */
    private AuthPolicyLock lock(AuthPolicyLockTarget target, long waitMillis) {
        return switch (target.type()) {
            case USER -> authPolicyLockManager.lockUser(this.parseNumericKey(target),
                waitMillis);
            case TENANT -> authPolicyLockManager.lockTenantWrite(this.parseNumericKey(target),
                waitMillis);
            case CLIENT -> authPolicyLockManager.lockClientWrite(target.key(), waitMillis);
        };
    }

    /**
     * 将锁目标键解析为数字 ID，非法值抛出非法状态异常。
     *
     * @param target 认证策略锁目标
     * @return 数字锁键
     */
    private Long parseNumericKey(AuthPolicyLockTarget target) {
        try {
            return Long.valueOf(target.key());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(target.type() + " 认证策略锁键不是有效数字：" + target
                .key(), e);
        }
    }

    /**
     * 逆序释放已获取的锁，单个释放失败仅记录告警。
     *
     * @param locks 已获取的锁列表
     */
    private void release(List<AuthPolicyLock> locks) {
        for (int i = locks.size() - 1; i >= 0; i--) {
            try {
                locks.get(i).close();
            } catch (RuntimeException e) {
                log.warn("释放认证策略写锁失败", e);
            }
        }
    }

    private record LockTargets(List<Long> menuIds,
        List<Long> roleIds,
        List<AuthPolicyLockTarget> policyTargets) {

        /**
         * 判断当前线程持有的锁是否覆盖上下文所需目标。
         *
         * @param current 当前写锁上下文
         * @return 是否已覆盖
         */
        boolean covers(LockTargets current) {
            return new HashSet<>(menuIds).containsAll(current.menuIds)
                && new HashSet<>(roleIds).containsAll(current.roleIds)
                && new HashSet<>(policyTargets).containsAll(current.policyTargets);
        }
    }
}

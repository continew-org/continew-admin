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

    @Autowired
    public AuthPolicyWriteLockWithRecheckAspect(ApplicationContext applicationContext,
        MenuPolicyLockManager menuPolicyLockManager,
        RolePolicyLockManager rolePolicyLockManager,
        AuthPolicyLockManager authPolicyLockManager) {
        this(applicationContext, menuPolicyLockManager, rolePolicyLockManager,
            authPolicyLockManager, System::nanoTime);
    }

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

    private Object proceed(ProceedingJoinPoint joinPoint, LockTargets targets) throws Throwable {
        AuthPolicyWriteLockContext.set(targets.menuIds(), targets.roleIds(),
            targets.policyTargets());
        try {
            return joinPoint.proceed();
        } finally {
            AuthPolicyWriteLockContext.clear();
        }
    }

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

    private static List<Long> normalizeIds(Collection<Long> ids) {
        if (ids == null) {
            return List.of();
        }
        return ids.stream().filter(Objects::nonNull).distinct().sorted().toList();
    }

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

    private long remainingWaitMillis(long deadlineNanos) {
        long remaining = TimeUnit.NANOSECONDS.toMillis(deadlineNanos - nanoClock.getAsLong());
        if (remaining <= 0) {
            throw RefreshTokenException.tooManyRequests("获取认证策略写锁超时，请稍后重试");
        }
        return remaining;
    }

    private AuthPolicyLock lock(AuthPolicyLockTarget target, long waitMillis) {
        return switch (target.type()) {
            case USER -> authPolicyLockManager.lockUser(this.parseNumericKey(target),
                waitMillis);
            case TENANT -> authPolicyLockManager.lockTenantWrite(this.parseNumericKey(target),
                waitMillis);
            case CLIENT -> authPolicyLockManager.lockClientWrite(target.key(), waitMillis);
        };
    }

    private Long parseNumericKey(AuthPolicyLockTarget target) {
        try {
            return Long.valueOf(target.key());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(target.type() + " 认证策略锁键不是有效数字：" + target
                .key(), e);
        }
    }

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

        boolean covers(LockTargets current) {
            return new HashSet<>(menuIds).containsAll(current.menuIds)
                && new HashSet<>(roleIds).containsAll(current.roleIds)
                && new HashSet<>(policyTargets).containsAll(current.policyTargets);
        }
    }
}

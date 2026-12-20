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

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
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
import top.continew.starter.auth.refresh.token.support.RefreshSessionStore;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * 认证策略写锁（锁后复核目标集合）切面
 *
 * <p>锁获取顺序与释放顺序和 Starter 写锁保持一致；目标集合在持锁后复核，出现新增目标时
 * 整体释放并重试，避免变更作用到未加锁的新成员。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
@RequiredArgsConstructor
public class AuthPolicyWriteLockWithRecheckAspect {

    private static final int MAX_ATTEMPTS = 8;

    private final RefreshSessionStore refreshSessionStore;
    private final ApplicationContext applicationContext;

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
        Object[] args = joinPoint.getArgs();
        List<AuthPolicyLockTarget> targets = normalize(resolver.resolve(args));
        List<AuthPolicyLock> locks = List.of();
        try {
            for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
                locks = this.acquire(targets);
                List<AuthPolicyLockTarget> current = normalize(resolver.resolve(args));
                if (targets.containsAll(current)) {
                    return joinPoint.proceed();
                }
                this.release(locks);
                locks = List.of();
                targets = current;
            }
            throw RefreshTokenException.tooManyRequests("认证策略目标持续变化，请稍后重试");
        } finally {
            this.release(locks);
        }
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

    private List<AuthPolicyLock> acquire(List<AuthPolicyLockTarget> targets) {
        List<AuthPolicyLock> locks = new ArrayList<>(targets.size());
        try {
            for (AuthPolicyLockTarget target : targets) {
                locks.add(this.lock(target));
            }
            return locks;
        } catch (RuntimeException e) {
            this.release(locks);
            throw e;
        }
    }

    private AuthPolicyLock lock(AuthPolicyLockTarget target) {
        return switch (target.type()) {
            case USER -> refreshSessionStore.lockUserPolicy(this.parseNumericKey(target));
            case TENANT -> refreshSessionStore
                .lockTenantPolicyWrite(this.parseNumericKey(target));
            case CLIENT -> refreshSessionStore.lockClientPolicyWrite(target.key());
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
}

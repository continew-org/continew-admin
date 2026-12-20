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

import top.continew.starter.auth.refresh.token.api.AuthPolicyLockTargetResolver;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 认证策略写锁（锁后复核目标集合）
 *
 * <p>用于锁目标来自角色当前成员等可变集合的写操作：获取锁后再次解析目标，若期间出现新的
 * 目标则释放已获取锁并连同新目标重试，确保操作执行时全部受影响对象均已持有写锁。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface AuthPolicyWriteLockWithRecheck {

    /**
     * 锁目标解析器
     *
     * @return 解析器类型
     */
    Class<? extends AuthPolicyLockTargetResolver> value();
}

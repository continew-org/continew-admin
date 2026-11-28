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

package top.continew.admin.system.service;

import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.i18n.SupportedLocales;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 本人语言偏好；缓存含未设置值，不依赖设备或用户级 SaSession。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Service
public class UserLocalePreferenceService {

    /**
     * 已验证的当前请求账号，不从请求参数绑定。
     */
    public static final String ACCOUNT_ATTRIBUTE = "continew.locale.account";
    private static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private final UserMapper users;
    private final RedissonClient redis;
    private final TransactionTemplate transaction;
    private final MessageSource messages;

    public UserLocalePreferenceService(UserMapper users, RedissonClient redis,
        PlatformTransactionManager transactionManager, MessageSource messages) {
        this.users = users;
        this.redis = redis;
        this.messages = messages;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /**
     * 鉴权后的令牌身份；未启用多租户时使用独立的单租户缓存域。
     *
     * @param userId 登录账号 ID
     * @param tenantId 经校验的令牌租户，单租户模式为空
     * @author Charles7c
     * @since 5.0.0
     */
    public record Account(long userId, Long tenantId) {

        private String key() {
            return CacheConstants.USER_LOCALE_KEY_PREFIX + (tenantId == null ? "single" : tenantId)
                + ":" + userId;
        }
    }

    /**
     * 读取已验证账号的偏好。存储暂不可用时只放弃本次语言选择，不阻断原业务请求。
     *
     * @param account 本次请求的账号
     * @return 规范语言，未设置或暂不可读时返回 null
     */
    public Locale find(Account account) {
        try {
            String key = account.key();
            RBucket<String> bucket = redis.getBucket(key, StringCodec.INSTANCE);
            String cached = bucket.get();
            if (cached != null) {
                return SupportedLocales.normalize(cached);
            }
            RLock lock = redis.getLock(key + ":lock");
            if (!acquire(lock)) {
                return null;
            }
            try {
                cached = bucket.get();
                if (cached == null) {
                    AtomicReference<String> stored = new AtomicReference<>();
                    TenantUtils.execute(account.tenantId(),
                        () -> stored.set(users.selectLocale(account.userId())));
                    cached = Objects.requireNonNullElse(stored.get(), "");
                    bucket.set(cached, CACHE_TTL);
                }
                return SupportedLocales.normalize(cached);
            } finally {
                unlock(lock);
            }
        } catch (RuntimeException e) {
            log.warn("账号语言偏好暂不可读，使用请求语言：{}", e.getClass().getSimpleName());
            return null;
        }
    }

    /**
     * 只更新本人语言；与冷缓存回填共用账号锁，提交后新请求才可回填。
     *
     * @param account 本次请求的账号
     * @param value 语言标记或受支持的别名
     */
    public void update(Account account, String value) {
        Locale locale = SupportedLocales.normalize(value);
        if (locale == null) {
            throw error("user.locale.unsupported", "请选择简体中文或英语");
        }
        String key = account.key();
        RLock lock = redis.getLock(key + ":lock");
        if (!acquire(lock)) {
            throw error("user.locale.busy", "语言偏好正在更新，请稍后重试");
        }
        try {
            redis.getBucket(key, StringCodec.INSTANCE).delete();
            String tag = locale.toLanguageTag();
            TenantUtils.execute(account.tenantId(),
                () -> transaction.executeWithoutResult(status -> {
                    if (users.updateLocale(account.userId(), tag) == 0
                        && !tag.equals(users.selectLocale(account.userId()))) {
                        throw error("user.locale.accountMissing", "账号不存在");
                    }
                }));
        } finally {
            unlock(lock);
        }
    }

    private BusinessException error(String key, String fallback) {
        return new BusinessException(
            messages.getMessage(key, null, fallback, LocaleContextHolder.getLocale()));
    }

    private boolean acquire(RLock lock) {
        try {
            return lock.tryLock(2, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void unlock(RLock lock) {
        try {
            lock.unlock();
        } catch (RuntimeException e) {
            // 数据库可能已提交，解锁失败不能反报保存失败；锁由 Redisson 看门狗管理。
            log.warn("释放账号语言偏好锁失败：{}", e.getClass().getSimpleName());
        }
    }
}

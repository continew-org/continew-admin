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
import org.redisson.api.RLocalCachedMap;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.redisson.api.options.LocalCachedMapOptions;
import org.redisson.api.options.LocalCachedMapOptions.EvictionPolicy;
import org.redisson.api.options.LocalCachedMapOptions.ReconnectionStrategy;
import org.redisson.api.options.LocalCachedMapOptions.SyncStrategy;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.system.model.entity.DictItemDO;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;

/**
 * 数据库字典缓存。本地命中不加锁；从 Redis 或数据库回填和提交后失效共用跨实例锁。
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
@Component
public class DictItemCache {

    // 只保留失效代次，不积压字典编码或业务数据。零表示没有待补偿的提交。
    private final AtomicLong pendingInvalidation = new AtomicLong();
    private final RLocalCachedMap<String, List<DictItemDO>> entries;
    private final Map<String, List<DictItemDO>> local;
    private final RLock fillLock;

    /**
     * 创建字典项本地缓存并配置淘汰与失效策略。
     *
     * @param redis Redis 客户端
     */
    public DictItemCache(RedissonClient redis) {
        String name = CacheConstants.DICT_KEY_PREFIX;
        entries = redis.getLocalCachedMap(LocalCachedMapOptions.<String, List<DictItemDO>>name(name)
            .cacheSize(1000).evictionPolicy(EvictionPolicy.LRU).timeToLive(Duration.ofHours(2))
            .syncStrategy(SyncStrategy.INVALIDATE)
            .reconnectionStrategy(ReconnectionStrategy.CLEAR));
        local = entries.getCachedMap();
        fillLock = redis.getLock(name + "fill-lock");
    }

    /**
     * 读取原始双语记录。事务中的快照不发布到共享缓存。
     *
     * @param code 字典编码
     * @param loader 按编码加载启用项
     * @return 按字典顺序排列的记录
     */
    public List<DictItemDO> get(String code, Supplier<List<DictItemDO>> loader) {
        if (TransactionSynchronizationManager.isActualTransactionActive()
            || pendingInvalidation.get() != 0) {
            return loader.get();
        }
        List<DictItemDO> cached = local.get(code);
        if (cached != null) {
            return cached;
        }
        try {
            fillLock.lock();
        } catch (RuntimeException e) {
            // Redis 暂不可用时仍允许本次请求直接读库，只是不发布到共享缓存。
            log.warn("字典缓存锁不可用，本次直接读取数据库：{}", e.getClass().getSimpleName());
            return loader.get();
        }
        try {
            if (pendingInvalidation.get() != 0) {
                return loader.get();
            }
            try {
                cached = entries.get(code);
            } catch (RuntimeException e) {
                log.warn("字典远程缓存不可读，本次直接读取数据库：{}", e.getClass().getSimpleName());
                return loader.get();
            }
            if (cached == null) {
                cached = new ArrayList<>(loader.get());
                try {
                    entries.fastPut(code, cached);
                    entries.expireIfNotSet(Duration.ofDays(1));
                } catch (RuntimeException e) {
                    log.warn("字典缓存回填失败，本次跳过共享缓存：{}", e.getClass().getSimpleName());
                }
            }
            return cached;
        } finally {
            try {
                fillLock.unlock();
            } catch (RuntimeException e) {
                log.warn("字典缓存锁释放失败：{}", e.getClass().getSimpleName());
            }
        }
    }

    /**
     * 提交后失效指定编码（无事务时立即执行）。
     *
     * @param code 字典编码
     */
    public void evict(String code) {
        invalidate(() -> {
            if (entries.fastRemove(code) == 0) {
                // Redis 中的键可能已到期，其他实例仍可能持有尚未到期的本地副本。
                entries.clearLocalCache();
            }
        });
    }

    /**
     * 提交后失效全部数据库字典，不影响枚举、菜单或其他缓存。
     */
    public void clear() {
        invalidate(this::clearEntries);
    }

    /**
     * 清空字典项本地缓存条目。
     */
    private void clearEntries() {
        if (!entries.delete()) {
            entries.clearLocalCache();
        }
    }

    /**
     * 在事务提交后执行字典缓存失效，失败时记录待补偿标记。
     *
     * @param action 缓存失效动作
     */
    private void invalidate(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            invalidateUnderLock(action);
            return;
        }
        // 清理本身失败时，等锁的冷读必须在拿到锁前就能看到补偿标记。锁操作也可能失败。
        TransactionUtils.afterCommit(() -> markPendingOnFailure(
            () -> invalidateUnderLock(() -> markPendingOnFailure(action))));
    }

    /**
     * 执行失效动作并累计失败补偿标记，仅首次失败记录告警。
     *
     * @param action 失效动作
     */
    private void markPendingOnFailure(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            if (pendingInvalidation.getAndIncrement() == 0) {
                log.warn("字典写入已提交，缓存失效待重试（{}）", e.getClass().getSimpleName());
            }
        }
    }

    /**
     * 在填充锁保护下执行缓存失效动作。
     *
     * @param action 失效动作
     */
    private void invalidateUnderLock(Runnable action) {
        fillLock.lock();
        try {
            action.run();
        } finally {
            fillLock.unlock();
        }
    }

    /**
     * 重试失败待补偿的字典缓存失效，成功后清除对应标记。
     */
    @Scheduled(fixedDelay = 30, timeUnit = TimeUnit.SECONDS)
    void retryPendingInvalidation() {
        long pending = pendingInvalidation.get();
        if (pending == 0) {
            return;
        }
        try {
            invalidateUnderLock(this::clearEntries);
        } catch (RuntimeException e) {
            log.warn("字典缓存补失效未完成（{}）", e.getClass().getSimpleName());
            return;
        }
        // 重试期间可能又有写入提交且失效失败，不能清除它的标记。
        if (pendingInvalidation.compareAndSet(pending, 0)) {
            log.info("字典缓存补失效已完成");
        }
    }
}

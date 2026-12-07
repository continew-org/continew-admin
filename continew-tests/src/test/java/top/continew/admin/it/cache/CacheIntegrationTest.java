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

package top.continew.admin.it.cache;

import static org.assertj.core.api.Assertions.assertThat;

import org.awaitility.Awaitility;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import top.continew.admin.it.BaseIntegrationTest;
import top.continew.starter.cache.multicache.util.CacheUtils;

import java.time.Duration;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 多级缓存集成测试
 *
 * <p>
 * 验证 multicache（Caffeine L1 + Redis L2）端到端行为：命令式写入落 Redis、回源加载
 * 后二次读取不再打源、evict 双层失效、evictAll 清除整个 cacheName。CacheUtils 命令式入口与
 * {@code @Cacheable} 注解共用同一 MultiLevelCacheManager，等价覆盖注解路径的底层语义。
 * </p>
 * <p>
 * 每个用例使用独立 cacheName 隔离 L1 残留；容器随 JVM 退出销毁，Redis 键不产生外部
 * 污染。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Testcontainers(disabledWithoutDocker = true)
class CacheIntegrationTest extends BaseIntegrationTest {

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    /**
     * 写入后 L2 落 Redis，且经统一入口可读回
     */
    @Test
    void putShouldLandInRedis() {
        String cacheName = uniqueCacheName();
        CacheUtils.put(cacheName, "string_key", "v1");

        // put 的 L2 写入经异步缓存写入器，按终态轮询等待键落库
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(stringRedisTemplate.keys(cacheName + "*"))
                .as("写入后 Redis 应出现对应键").isNotEmpty());
        assertThat(CacheUtils.<String>get(cacheName, "string_key")).isEqualTo("v1");
    }

    /**
     * 未命中回源加载并回填，二次读取命中缓存不再执行加载器
     */
    @Test
    void getShouldLoadThroughAndHitOnSecondRead() {
        String cacheName = uniqueCacheName();
        AtomicInteger loadCount = new AtomicInteger();

        String first = CacheUtils.get(cacheName, "load_key", () -> {
            loadCount.incrementAndGet();
            return "loaded";
        });
        String second = CacheUtils.get(cacheName, "load_key", () -> {
            loadCount.incrementAndGet();
            return "reloaded";
        });

        assertThat(first).isEqualTo("loaded");
        assertThat(second).as("二次读取应命中缓存而非回源").isEqualTo("loaded");
        Integer loadTimes = loadCount.get();
        assertThat(loadTimes).as("加载器只应执行一次").isEqualTo(1);
    }

    /**
     * evict 同时清除 L1 与 L2：统一入口读不到，Redis 键消失
     */
    @Test
    void evictShouldClearBothLevels() {
        String cacheName = uniqueCacheName();
        CacheUtils.put(cacheName, "evict_key", "v1");
        // put 的 L2 写入经异步缓存写入器，先等键落库再清除
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(stringRedisTemplate.keys(cacheName + "*"))
                .as("put 后 Redis 应出现对应键").isNotEmpty());

        CacheUtils.evict(cacheName, "evict_key");

        String evicted = CacheUtils.get(cacheName, "evict_key");
        assertThat(evicted).as("evict 后不应命中缓存").isNull();
        // L2 的 Redis 键清理经异步缓存写入器执行，以终态轮询等待其完成
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(stringRedisTemplate.keys(cacheName + "*"))
                .as("evict 后 Redis 键应消失").isEmpty());
    }

    /**
     * evictAll 清除 L1 与 L2，统一入口读不到，Redis 键消失
     */
    @Test
    void evictAllShouldClearWholeCache() {
        String cacheName = uniqueCacheName();
        CacheUtils.put(cacheName, "k1", "v1");
        CacheUtils.put(cacheName, "k2", "v2");
        // put 的 L2 写入同样经异步缓存写入器，先等键落库再清除
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> assertThat(stringRedisTemplate.keys(cacheName + "*"))
                .as("put 后 Redis 应出现两个键").hasSize(2));

        CacheUtils.evictAll(cacheName);

        // 统一入口读取走 L1 → L2 回源链路，put/evict 的异步写入完成前可能回源读到旧值，
        // 与 Redis 键消失断言一起按终态轮询
        Awaitility.await()
            .atMost(Duration.ofSeconds(5))
            .pollInterval(Duration.ofMillis(200))
            .untilAsserted(() -> {
                String k1AfterClear = CacheUtils.get(cacheName, "k1");
                String k2AfterClear = CacheUtils.get(cacheName, "k2");
                org.assertj.core.api.BDDAssertions.then(k1AfterClear)
                    .as("evictAll 后不应命中缓存").isNull();
                org.assertj.core.api.BDDAssertions.then(k2AfterClear)
                    .as("evictAll 后不应命中缓存").isNull();
                Set<String> remainingKeys = stringRedisTemplate.keys(cacheName + "*");
                org.assertj.core.api.BDDAssertions.then(remainingKeys)
                    .as("evictAll 后 Redis 键应消失").isEmpty();
            });
    }

    /**
     * 生成用例级唯一 cacheName，隔离用例间 L1 残留
     *
     * @return cacheName
     */
    private static String uniqueCacheName() {
        return "it_cache_" + System.nanoTime();
    }
}

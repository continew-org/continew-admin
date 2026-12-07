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

import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import top.continew.admin.system.mapper.ClientMapper;
import top.continew.admin.system.model.entity.ClientDO;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 客户端认证策略本地缓存
 *
 * <p>活跃时间判定要按请求读取客户端的闲置失效阈值，在线列表也要按客户端换算预计失效时间，
 * 而客户端配置极少变更，因此整表缓存 {@value #EXPIRE_MILLIS} 毫秒后重载，避免把数据库查询
 * 引入每个请求的链路。</p>
 *
 * <p>直接使用 Mapper 而不是 ClientService：ClientService 依赖在线用户服务，在线用户服务又需要
 * 本缓存的策略，走 Service 会形成循环依赖。sys_client 属于全局表，不需要携带租户上下文。</p>
 *
 * <p>客户端访问边界（接口路径、来源 IP、请求头绑定）与认证策略同表同快照加载，
 * 每个请求的边界判定不增加额外查询。</p>
 *
 * @author luoqiz
 * @author KAI
 * @since 5.0.0
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClientPolicyCache {

    /**
     * 缓存有效期（毫秒）
     */
    private static final long EXPIRE_MILLIS = 60_000;

    private final ClientMapper clientMapper;

    /**
     * 当前策略快照（策略映射 + 过期时刻），整体原子替换，读侧无锁；初始为尚未加载的空快照
     */
    private final AtomicReference<Snapshot> snapshotRef =
        new AtomicReference<>(new Snapshot(Collections.emptyMap(), Collections.emptyMap(), 0L,
            false));

    /**
     * 查询客户端认证策略
     *
     * @param clientId 客户端 ID
     * @return 认证策略，客户端不存在时返回不限闲置的默认策略
     */
    public ClientPolicy get(String clientId) {
        if (clientId == null) {
            return ClientPolicy.DEFAULT;
        }
        return this.snapshot().policies().getOrDefault(clientId, ClientPolicy.DEFAULT);
    }

    /**
     * 查询客户端访问边界
     *
     * @param clientId 客户端 ID
     * @return 访问边界，客户端不存在时返回不限制路径与 IP、不强制绑定的默认边界
     */
    public ClientBoundary getBoundary(String clientId) {
        if (clientId == null) {
            return ClientBoundary.DEFAULT;
        }
        return this.snapshot().boundaries().getOrDefault(clientId, ClientBoundary.DEFAULT);
    }

    /**
     * 查询全部客户端认证策略
     *
     * @return 客户端 ID 与认证策略的映射
     */
    public Map<String, ClientPolicy> all() {
        return this.snapshot().policies();
    }

    private Snapshot snapshot() {
        long now = System.currentTimeMillis();
        Snapshot current = this.snapshotRef.get();
        if (now < current.expireAt()) {
            return current;
        }
        synchronized (this) {
            current = this.snapshotRef.get();
            if (now < current.expireAt()) {
                return current;
            }
            Snapshot loaded;
            try {
                loaded = this.load(now + EXPIRE_MILLIS);
            } catch (RuntimeException e) {
                if (!current.loaded()) {
                    // 从未加载成功时没有可沿用的规则，空快照会让受限客户端按默认边界放行，宁可失败
                    throw e;
                }
                // 数据库抖动时沿用上一次快照，宁可短暂使用旧策略，也不要让认证链路整体失败。
                log.warn("加载客户端认证策略失败，沿用上一次缓存：{}", e.getMessage());
                // 失败也要退避一个周期：否则数据库异常期间每个请求都会重试查询一次。
                loaded = new Snapshot(current.policies(), current.boundaries(), now
                    + EXPIRE_MILLIS, true);
            }
            this.snapshotRef.set(loaded);
            return loaded;
        }
    }

    private Snapshot load(long expireAt) {
        List<ClientDO> clients = clientMapper.selectList(new LambdaQueryWrapper<ClientDO>()
            .select(ClientDO::getClientId,
                ClientDO::getRefreshTokenIdleTimeout,
                ClientDO::getRefreshTokenTimeout,
                ClientDO::getAccessPath,
                ClientDO::getDenyPath,
                ClientDO::getIpWhitelist,
                ClientDO::getStrictClientBinding));
        Map<String, ClientPolicy> policyByClientId = new HashMap<>(clients.size());
        Map<String, ClientBoundary> boundaryByClientId = new HashMap<>(clients.size());
        for (ClientDO client : clients) {
            policyByClientId.put(client.getClientId(), new ClientPolicy(ObjectUtil
                .defaultIfNull(client.getRefreshTokenIdleTimeout(), 0L),
                ObjectUtil
                    .defaultIfNull(client.getRefreshTokenTimeout(),
                        ClientPolicy.DEFAULT_REFRESH_TIMEOUT)));
            boundaryByClientId.put(client.getClientId(), this.toBoundary(client));
        }
        return new Snapshot(Collections.unmodifiableMap(policyByClientId), Collections
            .unmodifiableMap(boundaryByClientId), expireAt, true);
    }

    private ClientBoundary toBoundary(ClientDO client) {
        List<IpRange> ipWhitelist = null;
        if (client.getIpWhitelist() != null && !client.getIpWhitelist().isEmpty()) {
            // 白名单已配置却解析不出任何有效条目时保持「已限制」（空列表），整体拒绝，而不是放开。
            ipWhitelist = client.getIpWhitelist().stream().map(entry -> {
                IpRange range = IpRange.parse(entry);
                if (range == null) {
                    log.warn("忽略客户端 [{}] 的非法 IP 白名单条目 [{}]", client.getClientId(), entry);
                }
                return range;
            }).filter(Objects::nonNull).toList();
        }
        return new ClientBoundary(nonBlank(client.getAccessPath()), nonBlank(client.getDenyPath()),
            ipWhitelist, Boolean.TRUE.equals(client.getStrictClientBinding()));
    }

    private static List<String> nonBlank(List<String> values) {
        if (values == null) {
            return List.of();
        }
        return values.stream().filter(value -> value != null && !value.isBlank()).toList();
    }

    /**
     * 客户端认证策略
     *
     * @param idleTimeoutSeconds       闲置失效阈值（单位：秒，0：不限制）
     * @param refreshTokenTimeoutSeconds Refresh Token 绝对有效期（单位：秒）
     */
    public record ClientPolicy(long idleTimeoutSeconds, long refreshTokenTimeoutSeconds) {

        /**
         * 默认 Refresh Token 绝对有效期（30 天），与数据库字段默认值保持一致
         */
        public static final long DEFAULT_REFRESH_TIMEOUT = 2_592_000L;

        /**
         * 默认策略：不限闲置失效
         */
        public static final ClientPolicy DEFAULT = new ClientPolicy(0L, DEFAULT_REFRESH_TIMEOUT);
    }

    /**
     * 客户端访问边界
     *
     * @param accessPaths         允许访问的接口路径（Ant 风格，空：不限制）
     * @param denyPaths           拒绝访问的接口路径（Ant 风格，优先于允许路径）
     * @param ipWhitelist         允许的来源 IP 范围（{@code null}：不限制；空列表：已限制但没有有效条目，
     *                            拒绝所有来源）
     * @param strictClientBinding 是否要求请求头客户端 ID 与令牌声明一致
     */
    public record ClientBoundary(List<String> accessPaths, List<String> denyPaths,
        List<IpRange> ipWhitelist, boolean strictClientBinding) {

        /**
         * 默认边界：不限制路径与来源 IP，不强制绑定请求头
         */
        public static final ClientBoundary DEFAULT = new ClientBoundary(List.of(), List.of(),
            null, false);

        /**
         * 是否配置了路径规则
         *
         * @return 允许或拒绝路径任一非空时为 {@code true}
         */
        public boolean hasPathRules() {
            return !accessPaths.isEmpty() || !denyPaths.isEmpty();
        }

        /**
         * 是否配置了来源 IP 白名单
         *
         * @return 已配置白名单时为 {@code true}
         */
        public boolean restrictsIp() {
            return ipWhitelist != null;
        }

        /**
         * 来源 IP 是否被允许
         *
         * @param ip 可信来源 IP 文本
         * @return 未配置白名单，或命中白名单任一范围时为 {@code true}
         */
        public boolean allowsIp(String ip) {
            if (ipWhitelist == null) {
                return true;
            }
            byte[] address = IpRange.parseAddress(ip);
            return address != null && ipWhitelist.stream().anyMatch(range -> range
                .contains(address));
        }
    }

    /**
     * 策略快照
     *
     * @param policies   客户端 ID 与认证策略的映射（不可变）
     * @param boundaries 客户端 ID 与访问边界的映射（不可变）
     * @param expireAt   快照过期时刻（epoch 毫秒）
     * @param loaded     是否来自一次成功的加载
     */
    private record Snapshot(Map<String, ClientPolicy> policies,
        Map<String, ClientBoundary> boundaries, long expireAt, boolean loaded) {
    }
}

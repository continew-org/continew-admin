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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.auth.support.ClientPolicyCache.ClientBoundary;
import top.continew.admin.system.mapper.ClientMapper;
import top.continew.admin.system.model.entity.ClientDO;

import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 客户端策略缓存快照单元测试，覆盖访问边界的预解析、默认值与加载失败回退。
 *
 * @author KAI
 * @since 5.0.0
 */
class ClientPolicyCacheTest {

    private ClientMapper clientMapper;
    private ClientPolicyCache cache;

    @BeforeEach
    void setUp() {
        // 初始化 ClientDO 的 MyBatis-Plus Lambda 列缓存，避免构造 LambdaQueryWrapper 时找不到实体元数据
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(),
            ClientDO.class.getName());
        TableInfoHelper.initTableInfo(assistant, ClientDO.class);
        clientMapper = mock(ClientMapper.class);
        cache = new ClientPolicyCache(clientMapper);
    }

    @Test
    void shouldExposeBoundaryRulesFromTheSameSnapshot() {
        ClientDO client = client("web");
        client.setAccessPath(List.of("/system/**", "/auth/**"));
        client.setDenyPath(List.of("/system/user/**"));
        client.setIpWhitelist(List.of("203.0.113.0/24", "2001:db8::1"));
        client.setStrictClientBinding(true);
        client.setRefreshTokenIdleTimeout(600L);
        when(clientMapper.selectList(any())).thenReturn(List.of(client));

        ClientBoundary boundary = cache.getBoundary("web");

        assertEquals(List.of("/system/**", "/auth/**"), boundary.accessPaths());
        assertEquals(List.of("/system/user/**"), boundary.denyPaths());
        assertTrue(boundary.hasPathRules());
        assertTrue(boundary.strictClientBinding());
        assertTrue(boundary.restrictsIp());
        assertTrue(boundary.allowsIp("203.0.113.9"));
        assertTrue(boundary.allowsIp("2001:db8::1"));
        assertFalse(boundary.allowsIp("198.51.100.1"));
        assertFalse(boundary.allowsIp("not-an-ip"));
        assertEquals(600L, cache.get("web").idleTimeoutSeconds());
        // 策略与边界来自同一次整表加载，热路径不会再查询
        verify(clientMapper, times(1)).selectList(any());
    }

    @Test
    void shouldTreatMissingRulesAsUnrestricted() {
        when(clientMapper.selectList(any())).thenReturn(List.of(client("web")));

        ClientBoundary boundary = cache.getBoundary("web");

        assertFalse(boundary.hasPathRules());
        assertFalse(boundary.restrictsIp());
        assertFalse(boundary.strictClientBinding());
        assertTrue(boundary.allowsIp("198.51.100.1"));
    }

    @Test
    void shouldFallBackToUnrestrictedDefaultForUnknownClient() {
        when(clientMapper.selectList(any())).thenReturn(List.of(client("web")));

        assertSame(ClientBoundary.DEFAULT, cache.getBoundary("unknown"));
        assertSame(ClientBoundary.DEFAULT, cache.getBoundary(null));
    }

    @Test
    void shouldKeepWhitelistRestrictedWhenNoEntryIsValid() {
        ClientDO client = client("web");
        client.setIpWhitelist(List.of("bogus", "300.1.1.1"));
        when(clientMapper.selectList(any())).thenReturn(List.of(client));

        ClientBoundary boundary = cache.getBoundary("web");

        assertTrue(boundary.restrictsIp());
        assertFalse(boundary.allowsIp("198.51.100.1"));
        assertFalse(boundary.allowsIp("300.1.1.1"));
    }

    @Test
    void shouldDropBlankPathEntries() {
        ClientDO client = client("web");
        client.setDenyPath(Arrays.asList("/system/**", " ", null));
        when(clientMapper.selectList(any())).thenReturn(List.of(client));

        assertEquals(List.of("/system/**"), cache.getBoundary("web").denyPaths());
    }

    @Test
    void shouldKeepPreviousSnapshotWhenReloadFails() throws ReflectiveOperationException {
        ClientDO client = client("web");
        client.setDenyPath(List.of("/system/**"));
        when(clientMapper.selectList(any())).thenReturn(List.of(client))
            .thenThrow(new IllegalStateException("db down"));
        assertEquals(List.of("/system/**"), cache.getBoundary("web").denyPaths());

        expireSnapshot();

        // 重载失败时旧规则必须继续生效，而不是放开限制
        assertEquals(List.of("/system/**"), cache.getBoundary("web").denyPaths());
        verify(clientMapper, times(2)).selectList(any());
        // 失败后退避一个缓存周期，数据库故障期间不能每个请求都回源
        assertEquals(List.of("/system/**"), cache.getBoundary("web").denyPaths());
        verify(clientMapper, times(2)).selectList(any());
    }

    @Test
    void shouldFailInsteadOfAllowingWhenNeverLoaded() {
        ClientDO client = client("web");
        client.setDenyPath(List.of("/system/**"));
        when(clientMapper.selectList(any())).thenThrow(new IllegalStateException("db down"))
            .thenReturn(List.of(client));

        // 从未加载成功时空快照会按默认边界放行受限客户端，必须让请求失败
        assertThrows(IllegalStateException.class, () -> cache.getBoundary("web"));
        // 不退避：恢复后的下一次读取立即加载到规则
        assertEquals(List.of("/system/**"), cache.getBoundary("web").denyPaths());
        verify(clientMapper, times(2)).selectList(any());
    }

    /**
     * 把当前快照的过期时刻改为 0，使下一次读取触发重载
     */
    @SuppressWarnings("unchecked")
    private void expireSnapshot() throws ReflectiveOperationException {
        AtomicReference<Object> ref = (AtomicReference<Object>) ReflectionTestUtils.getField(cache,
            "snapshotRef");
        Object snapshot = ref.get();
        Constructor<?> constructor = snapshot.getClass().getDeclaredConstructors()[0];
        constructor.setAccessible(true);
        ref.set(constructor.newInstance(ReflectionTestUtils.invokeMethod(snapshot, "policies"),
            ReflectionTestUtils.invokeMethod(snapshot, "boundaries"), 0L, ReflectionTestUtils
                .invokeMethod(snapshot, "loaded")));
    }

    private ClientDO client(String clientId) {
        ClientDO client = new ClientDO();
        client.setClientId(clientId);
        return client;
    }
}

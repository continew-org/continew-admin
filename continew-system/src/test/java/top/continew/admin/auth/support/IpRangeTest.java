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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * IP 范围解析与匹配单元测试。
 *
 * @author KAI
 * @since 5.0.0
 */
class IpRangeTest {

    @Test
    void shouldMatchSingleIpv4Only() {
        IpRange range = IpRange.parse("203.0.113.7");

        assertTrue(contains(range, "203.0.113.7"));
        assertFalse(contains(range, "203.0.113.8"));
    }

    @Test
    void shouldMatchIpv4CidrBoundaries() {
        IpRange range = IpRange.parse("203.0.113.0/25");

        assertTrue(contains(range, "203.0.113.0"));
        assertTrue(contains(range, "203.0.113.127"));
        assertFalse(contains(range, "203.0.113.128"));
        assertFalse(contains(range, "203.0.112.255"));
    }

    @Test
    void shouldMatchNonByteAlignedPrefix() {
        IpRange range = IpRange.parse("10.16.0.0/12");

        assertTrue(contains(range, "10.31.255.255"));
        assertFalse(contains(range, "10.32.0.0"));
    }

    @Test
    void shouldMatchIpv6CidrAndCompressedForms() {
        IpRange range = IpRange.parse("2001:db8::/32");

        assertTrue(contains(range, "2001:db8:ffff::1"));
        assertTrue(contains(range, "2001:0DB8:0:0:0:0:0:1"));
        assertFalse(contains(range, "2001:db9::1"));
        assertTrue(contains(IpRange.parse("::1"), "0:0:0:0:0:0:0:1"));
    }

    @Test
    void shouldTreatIpv4MappedIpv6AsIpv4() {
        assertTrue(contains(IpRange.parse("10.0.0.0/8"), "::ffff:10.1.2.3"));
        assertTrue(contains(IpRange.parse("::ffff:10.0.0.1"), "10.0.0.1"));
        assertFalse(contains(IpRange.parse("10.0.0.0/8"), "2001:db8::1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"::ffff:10.0.0.0/8", "::ffff:a00:0/104", "::ffff:0:0/96"})
    void shouldRejectCidrOnIpv4MappedIpv6(String text) {
        // 按 IPv6 语义 ::ffff:10.0.0.0/8 会覆盖全部 IPv4，网段只接受 IPv4 写法
        assertNull(IpRange.parse(text));
    }

    @Test
    void shouldMatchEverythingWithZeroPrefix() {
        assertTrue(contains(IpRange.parse("0.0.0.0/0"), "198.51.100.1"));
        assertFalse(contains(IpRange.parse("0.0.0.0/0"), "2001:db8::1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "abc", "1.2.3", "1.2.3.4.5", "256.1.1.1", "01.2.3.4",
        "1.2.3.4/33", "1.2.3.4/", "1.2.3.4/-1", "1.2.3.4/a", "1.2.3.4/0008", "::1/129", "1::2::3",
        "[::1]", "fe80::1%eth0", "localhost", "1.2.3.4 ", "1.2.3.4/8/8", "gggg::1"})
    void shouldRejectMalformedEntries(String text) {
        assertNull(IpRange.parse(text));
    }

    @Test
    void shouldNeverMatchMalformedAddress() {
        IpRange range = IpRange.parse("0.0.0.0/0");

        assertNotNull(range);
        assertFalse(range.contains(IpRange.parseAddress("unknown")));
        assertFalse(range.contains(null));
    }

    private boolean contains(IpRange range, String ip) {
        return range.contains(IpRange.parseAddress(ip));
    }
}

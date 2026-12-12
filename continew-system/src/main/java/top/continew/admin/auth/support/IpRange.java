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

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;

/**
 * IP 地址范围，支持单个 IPv4 / IPv6 地址与 CIDR
 *
 * <p>内部统一为 16 字节：IPv4 按 IPv4 映射地址（::ffff:a.b.c.d）存储，因此 {@code 10.0.0.0/8}
 * 与 {@code ::ffff:10.0.0.1} 可以互相匹配，双栈监听下 {@code remoteAddr} 的两种写法判定一致。</p>
 *
 * @author KAI
 * @since 5.0.0
 */
public final class IpRange {

    private static final int ADDRESS_LENGTH = 16;
    private static final int IPV4_PREFIX_OFFSET = 96;

    private final byte[] network;
    private final int prefixLength;

    private IpRange(byte[] network, int prefixLength) {
        this.network = network;
        this.prefixLength = prefixLength;
    }

    /**
     * 解析 IP 范围
     *
     * @param text 单个 IPv4 / IPv6 地址，或 {@code 地址/前缀长度} 形式的 CIDR；IPv4 映射的 IPv6 地址
     *             （{@code ::ffff:a.b.c.d}）只接受单个地址，网段须写成 IPv4 形式
     * @return IP 范围，格式非法时返回 {@code null}
     */
    public static IpRange parse(String text) {
        if (text == null) {
            return null;
        }
        int slash = text.indexOf('/');
        String addressText = slash < 0 ? text : text.substring(0, slash);
        boolean ipv6 = addressText.indexOf(':') >= 0;
        byte[] address = parseAddress(addressText);
        if (address == null) {
            return null;
        }
        if (slash < 0) {
            return new IpRange(address, ADDRESS_LENGTH * 8);
        }
        // 映射地址按 IPv6 语义取前缀会远大于运维按 IPv4 理解的网段（::ffff:10.0.0.0/8 实际覆盖全部 IPv4）
        if (ipv6 && isIpv4Mapped(address)) {
            return null;
        }
        int prefix = parsePrefix(text.substring(slash + 1), ipv6 ? ADDRESS_LENGTH * 8 : 32);
        if (prefix < 0) {
            return null;
        }
        return new IpRange(address, ipv6 ? prefix : prefix + IPV4_PREFIX_OFFSET);
    }

    /**
     * 解析单个 IP 地址字面量
     *
     * <p>只接受纯字面量（不做域名解析），IPv4 要求四段十进制且不允许前导零，避免被解释为
     * 八进制而与实际来源地址不一致。</p>
     *
     * @param text IP 地址文本
     * @return 16 字节地址，格式非法时返回 {@code null}
     */
    public static byte[] parseAddress(String text) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        if (text.indexOf(':') < 0) {
            return parseIpv4(text);
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (Character.digit(c, 16) < 0 && c != ':' && c != '.') {
                return null;
            }
        }
        try {
            // 含冒号的文本只会按 IPv6 字面量解析，解析失败直接抛异常，不会触发域名解析
            return toMapped(InetAddress.getByName(text).getAddress());
        } catch (UnknownHostException e) {
            return null;
        }
    }

    /**
     * 判断地址是否落在当前范围内
     *
     * @param address {@link #parseAddress(String)} 返回的 16 字节地址
     * @return 是否命中
     */
    public boolean contains(byte[] address) {
        if (address == null || address.length != ADDRESS_LENGTH) {
            return false;
        }
        int fullBytes = prefixLength / 8;
        if (!Arrays.equals(network, 0, fullBytes, address, 0, fullBytes)) {
            return false;
        }
        int remainingBits = prefixLength % 8;
        if (remainingBits == 0) {
            return true;
        }
        int mask = 0xFF << (8 - remainingBits);
        return (network[fullBytes] & mask) == (address[fullBytes] & mask);
    }

    private static int parsePrefix(String text, int maxPrefix) {
        if (text.isEmpty() || text.length() > 3) {
            return -1;
        }
        int value = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value <= maxPrefix ? value : -1;
    }

    private static byte[] parseIpv4(String text) {
        String[] parts = text.split("\\.", -1);
        if (parts.length != 4) {
            return null;
        }
        byte[] ipv4 = new byte[4];
        for (int i = 0; i < 4; i++) {
            String part = parts[i];
            if (part.isEmpty() || part.length() > 3 || part.length() > 1 && part.charAt(0) == '0') {
                return null;
            }
            int value = 0;
            for (int j = 0; j < part.length(); j++) {
                char c = part.charAt(j);
                if (c < '0' || c > '9') {
                    return null;
                }
                value = value * 10 + (c - '0');
            }
            if (value > 255) {
                return null;
            }
            ipv4[i] = (byte) value;
        }
        return toMapped(ipv4);
    }

    private static boolean isIpv4Mapped(byte[] address) {
        for (int i = 0; i < 10; i++) {
            if (address[i] != 0) {
                return false;
            }
        }
        return address[10] == (byte) 0xFF && address[11] == (byte) 0xFF;
    }

    private static byte[] toMapped(byte[] address) {
        if (address.length == ADDRESS_LENGTH) {
            return address;
        }
        byte[] mapped = new byte[ADDRESS_LENGTH];
        mapped[10] = (byte) 0xFF;
        mapped[11] = (byte) 0xFF;
        System.arraycopy(address, 0, mapped, 12, 4);
        return mapped;
    }
}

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

package top.continew.admin.common.i18n;

import lombok.AccessLevel;
import lombok.NoArgsConstructor;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 管理端支持的语言及请求语言协商规则
 *
 * @author Charles7c
 * @since 5.0.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public final class SupportedLocales {

    private static final Pattern LANGUAGE_RANGE = Pattern.compile(
        "([^;\\s]+)(?:\\s*;\\s*q=([01](?:\\.\\d{0,3})?))?", Pattern.CASE_INSENSITIVE);

    /**
     * 将支持的语言及其别名规范化，不支持或未设置时返回 null。
     *
     * @param value 语言标记
     * @return 规范语言
     */
    public static Locale normalize(String value) {
        if (value == null) {
            return null;
        }
        return switch (value.strip().replace('_', '-').toLowerCase(Locale.ROOT)) {
            case "zh", "zh-cn" -> Locale.SIMPLIFIED_CHINESE;
            case "en", "en-us" -> Locale.US;
            default -> null;
        };
    }

    /**
     * 显式参数优先，未指定时协商请求头，最终回退简体中文。
     *
     * @param explicit       临时语言参数
     * @param acceptLanguage 浏览器语言范围与权重
     * @return 本次请求的规范语言
     */
    public static Locale select(String explicit, String acceptLanguage) {
        if (explicit != null && !explicit.isBlank()) {
            return normalizeOrChinese(explicit);
        }
        if (acceptLanguage == null || acceptLanguage.isBlank()) {
            return Locale.SIMPLIFIED_CHINESE;
        }
        return bestMatch(parseWeights(acceptLanguage));
    }

    /**
     * 规范化语言标签，无法识别时回退为简体中文。
     *
     * @param value 语言标签
     * @return 规范化的语言环境
     */
    private static Locale normalizeOrChinese(String value) {
        Locale locale = normalize(value);
        return locale != null ? locale : Locale.SIMPLIFIED_CHINESE;
    }

    /**
     * 按语言权重选择最佳匹配语言，通配符仅覆盖无显式权重的语言。
     *
     * @param weights 语言权重映射
     * @return 最匹配的语言环境
     */
    private static Locale bestMatch(Map<Locale, Double> weights) {
        Locale best = Locale.SIMPLIFIED_CHINESE;
        double highest = 0;
        for (Map.Entry<Locale, Double> entry : weights.entrySet()) {
            Locale range = entry.getKey();
            if (Locale.ROOT.equals(range)) {
                // 通配符仅覆盖没有显式权重的语言，包括不能覆盖 q=0 的拒绝项。
                range = weights.containsKey(Locale.SIMPLIFIED_CHINESE) ? Locale.US
                    : Locale.SIMPLIFIED_CHINESE;
                if (weights.containsKey(range)) {
                    continue;
                }
            }
            if (entry.getValue() > highest) {
                best = range;
                highest = entry.getValue();
            }
        }
        return best;
    }

    /**
     * 在记录自身的两列之间选择展示文字，没有英文时原样返回主值。
     *
     * @param primary 主值
     * @param english 可空的英文译文
     * @param locale  本次请求的规范语言
     * @return 展示文字
     */
    public static String displayLabel(String primary, String english, Locale locale) {
        return Locale.US.equals(locale) && english != null && !english.isBlank() ? english
            : primary;
    }

    /**
     * 解析 Accept-Language 请求头中的语言范围与权重。
     *
     * @param header 语言请求头
     * @return 语言权重映射
     */
    private static Map<Locale, Double> parseWeights(String header) {
        Map<Locale, Double> weights = new LinkedHashMap<>();
        Set<Locale> regional = new HashSet<>();
        for (String item : header.split(",")) {
            Matcher matcher = LANGUAGE_RANGE.matcher(item.strip());
            if (!matcher.matches()) {
                continue;
            }
            addWeight(matcher, weights, regional);
        }
        return weights;
    }

    /**
     * 将单个语言范围的权重写入映射并记录区域语言。
     *
     * @param matcher 语言范围正则匹配器
     * @param weights 语言权重映射
     * @param regional 区域语言集合
     */
    private static void addWeight(Matcher matcher, Map<Locale, Double> weights,
        Set<Locale> regional) {
        String tag = matcher.group(1);
        if (tag == null) {
            return;
        }
        Locale range = "*".equals(tag) ? Locale.ROOT : normalize(tag);
        boolean regionalTag = tag.indexOf('-') >= 0 || tag.indexOf('_') >= 0;
        Double weight = parseWeight(matcher.group(2));
        if (range == null || weight == null || (!regionalTag && regional.contains(range))) {
            return;
        }
        // 地区范围决定该候选的权重，包括 q=0；泛语言仅在未指定地区时生效。
        if (regionalTag && regional.add(range)) {
            weights.remove(range);
        }
        if (weight > weights.getOrDefault(range, -1.0)) {
            // 同等具体的范围按最高权重首次出现的位置参与同权排序。
            weights.remove(range);
            weights.put(range, weight);
        }
    }

    /**
     * 解析 q 权重。
     *
     * @param quality 权重文本，可为空
     * @return 合法权重；超过 1 的非法权重返回 null，由调用方忽略该候选
     */
    private static Double parseWeight(String quality) {
        if (quality == null) {
            return 1.0;
        }
        double weight = Double.parseDouble(quality);
        return weight <= 1 ? weight : null;
    }
}

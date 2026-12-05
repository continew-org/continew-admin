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

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.support.ResourceBundleMessageSource;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * 支持的语言、优先级与中文根资源契约
 *
 * @author Charles7c
 * @since 5.0.0
 */
class SupportedLocalesTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        " | | | zh-CN", " | | zh-CN;q=0.2,en-US;q=0.9 | en-US",
        " | | EN_us,zh;q=1 | en-US", " | | zh,en;q=1 | zh-CN",
        " | | en;q=0.1,zh;q=0.9,en-US;q=0.9 | zh-CN",
        " | | fr,zh;q=bad,en;q=0.2 | en-US", " | | en;q=0,* | zh-CN",
        " | | *,zh-CN;q=0 | en-US", " | | *,en;q=0.2 | zh-CN",
        " | | en;q=1,en-US;q=0,zh;q=0.5 | zh-CN",
        " | | en-US;q=0,en;q=1,zh | zh-CN", " | | zh;q=0,zh-CN;q=1,en;q=0.5 | zh-CN",
        " | | en-US;q=0,*;q=1,en;q=1 | zh-CN", " | | zh-CN;q=0,zh;q=1,en;q=0.1 | en-US",
        " | | en;q=0,zh;q=0 | zh-CN", " | | fr,de | zh-CN",
        " | | en;q=1.5,en;q=NaN | zh-CN", "en_US | zh | zh | en-US",
        "fr | en | en | zh-CN", "' ' | zh_CN | en | zh-CN", " | invalid | en | en-US"})
    void selectsBySourceThenByPositiveWeight(String explicit, String preference, String header,
        String expected) {
        assertThat(SupportedLocales.select(explicit, SupportedLocales.normalize(preference), header)
            .toLanguageTag()).isEqualTo(expected);
    }

    @Test
    void unsupportedStoredLanguageFallsThroughToTheRequestHeader() {
        assertThat(SupportedLocales.select(null, Locale.FRENCH, "en")).isEqualTo(Locale.US);
    }

    @Test
    void bundlesProvideDefaultResponsesWithoutReturningUnknownCodes() {
        ResourceBundleMessageSource source = new ResourceBundleMessageSource();
        source.setBasename("i18n/messages");
        source.setDefaultEncoding(StandardCharsets.UTF_8.name());
        source.setFallbackToSystemLocale(false);
        assertThat(source.getMessage("0", null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
        assertThat(source.getMessage("0", null, Locale.US)).isEqualTo("Operation successful");
        assertThat(source.getMessage("1", null, Locale.US))
            .isEqualTo("Server error. Please contact the administrator.");
        assertThat(source.getMessage("599", null, null, Locale.US)).isNull();
    }
}

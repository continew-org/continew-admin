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

package top.continew.admin.system.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.hutool.core.util.ClassUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.enums.GenderEnum;
import top.continew.admin.system.mapper.DictItemMapper;
import top.continew.admin.system.model.entity.DictItemDO;
import top.continew.admin.system.model.req.DictItemReq;
import top.continew.admin.system.service.DictItemCache;
import top.continew.starter.core.autoconfigure.application.ApplicationProperties;
import top.continew.starter.core.enums.BaseEnum;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;

import jakarta.validation.Validator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * 字典项业务实现单元测试。
 *
 * <p>覆盖字典值查重、枚举字典内存缓存命中与初始化、字典码查询的缓存加载、
 * 按字典批量删除与缓存清理。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class DictItemServiceImplTest {

    private static final Long DICT_ID = 5L;

    private DictItemMapper dictItemMapper;
    private DictItemServiceImpl dictItemService;
    private MockedStatic<SpringUtil> springUtilMock;
    private final DictItemCache itemCache = mock(DictItemCache.class);

    @BeforeEach
    void setUp() {
        springUtilMock = mockStatic(SpringUtil.class);
        Validator validator = mock(Validator.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class))
            .thenReturn(validator);
        dictItemMapper = mock(DictItemMapper.class);
        ApplicationProperties properties = new ApplicationProperties();
        properties.setBasePackage("top.continew.admin");
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("i18n/business");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        dictItemService =
            new DictItemServiceImpl(properties, messages, new TenantExtensionProperties(),
                itemCache);
        ReflectionTestUtils.setField(dictItemService, "baseMapper", dictItemMapper);
        try (MockedStatic<ClassUtil> scanner = mockStatic(ClassUtil.class)) {
            scanner.when(() -> ClassUtil.scanPackageBySuper("top.continew.admin", BaseEnum.class))
                .thenReturn(Set.of(GenderEnum.class, SampleEnum.class));
            dictItemService.init();
        }
    }

    @AfterEach
    void tearDown() {
        springUtilMock.close();
    }

    @Test
    void shouldRejectDuplicateValueOnCreate() {
        stubValueRepeat(true);
        DictItemReq req = req("male");

        BusinessException exception = assertThrows(BusinessException.class,
            () -> dictItemService.beforeCreate(req));

        assertEquals("字典值为 [male] 的字典项已存在", exception.getMessage());
        verify(itemCache, never()).clear();
    }

    @Test
    void shouldEvictCacheOnCreateWhenNoRepeat() {
        stubValueRepeat(false);

        DictItemReq request = req("male");
        dictItemService.beforeCreate(request);
        verifyNoInteractions(itemCache);
        dictItemService.afterCreate(request, new DictItemDO());

        verify(itemCache).clear();
    }

    @Test
    void shouldRejectDuplicateValueOnUpdate() {
        stubValueRepeat(true);
        DictItemReq req = req("male");

        BusinessException exception = assertThrows(BusinessException.class,
            () -> dictItemService.beforeUpdate(req, 9L));

        assertEquals("字典值为 [male] 的字典项已存在", exception.getMessage());
    }

    @Test
    void shouldReturnEnumCacheWhenHit() {
        List<LabelValueResp> english = dictItemService.listByDictCode("GENDER_ENUM", Locale.US);
        List<LabelValueResp> chinese = dictItemService.listByDictCode("gender_enum");
        assertEquals("Male", english.get(1).getLabel());
        assertEquals("男", chinese.get(1).getLabel());
        assertEquals(1, english.get(1).getValue());
        assertNotSame(english.get(1), chinese.get(1));
        english.get(1).setLabel("changed");
        assertEquals("Male", dictItemService.listByDictCode("gender_enum", Locale.US).get(1)
            .getLabel());
        verifyNoInteractions(itemCache);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldLoadFromDatabaseWhenEnumCacheMiss() {
        DictItemDO row = new DictItemDO();
        row.setLabel("启用");
        row.setLabelEn("On");
        row.setValue("01");
        row.setColor("green");
        when(dictItemMapper.listByDictCode("status")).thenReturn(List.of(row));
        Map<String, List<DictItemDO>> cache = new HashMap<>();
        when(itemCache.get(eq("status"), any()))
            .thenAnswer(invocation -> {
                Supplier<List<DictItemDO>> loader = invocation.getArgument(1);
                if (cache.isEmpty()) {
                    cache.put("status", loader.get());
                }
                return cache.get("status");
            });

        LabelValueResp english = dictItemService.listByDictCode("status", Locale.US).get(0);
        assertEquals("On", english.getLabel());
        assertEquals("01", english.getValue());
        assertEquals("green", english.getExtra());
        english.setLabel("changed");
        assertEquals("启用", dictItemService.listByDictCode("status").get(0).getLabel());
        assertEquals("On", dictItemService.listByDictCode("status", Locale.US).get(0).getLabel());
        verify(dictItemMapper).listByDictCode("status");
    }

    @Test
    void shouldSkipDeleteWhenIdsEmpty() {
        dictItemService.deleteByDictIds(List.of());

        verify(dictItemMapper, never()).lambdaUpdate();
        verify(itemCache, never()).clear();
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldDeleteAndEvictWhenIdsPresent() {
        LambdaUpdateChainWrapper<DictItemDO> chain = mock(LambdaUpdateChainWrapper.class);
        when(dictItemMapper.lambdaUpdate()).thenReturn(chain);
        lenient().when(chain.in(any(SFunction.class), any(java.util.Collection.class)))
            .thenReturn(chain);
        when(chain.remove()).thenReturn(true);

        dictItemService.deleteByDictIds(List.of(DICT_ID));

        verify(chain).remove();
        verify(itemCache).clear();
    }

    @Test
    void shouldListEnumDictNamesFromCache() {
        assertEquals(Set.of("gender_enum", "sample_enum"),
            Set.copyOf(dictItemService.listEnumDictNames()));
    }

    @Test
    void shouldUseOriginalEnumDescriptionWhenNoTranslationExists() {
        List<LabelValueResp> items = dictItemService.listByDictCode("sample_enum", Locale.US);
        assertEquals(1, items.size());
        assertEquals("示例一", items.get(0).getLabel());
        assertEquals("one", items.get(0).getValue());
    }

    private DictItemReq req(String value) {
        DictItemReq req = new DictItemReq();
        req.setLabel(value);
        req.setValue(value);
        req.setDictId(DICT_ID);
        return req;
    }

    @SuppressWarnings("unchecked")
    private void stubValueRepeat(boolean exists) {
        LambdaQueryChainWrapper<DictItemDO> chain = mock(LambdaQueryChainWrapper.class);
        when(dictItemMapper.lambdaQuery()).thenReturn(chain);
        lenient().when(chain.eq(any(SFunction.class), any())).thenReturn(chain);
        lenient().when(chain.ne(anyBoolean(), any(SFunction.class), any())).thenReturn(chain);
        when(chain.exists()).thenReturn(exists);
    }

    private enum SampleEnum implements BaseEnum<String> {

        ONE("one", "示例一");

        private final String value;
        private final String description;

        SampleEnum(String value, String description) {
            this.value = value;
            this.description = description;
        }

        @Override
        public String getValue() {
            return value;
        }

        @Override
        public String getDescription() {
            return description;
        }
    }
}

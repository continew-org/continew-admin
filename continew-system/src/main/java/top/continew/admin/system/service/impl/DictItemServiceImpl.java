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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ArrayUtil;
import cn.hutool.core.util.ClassUtil;
import cn.hutool.core.util.StrUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.MessageSource;
import org.springframework.stereotype.Service;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.common.i18n.SupportedLocales;
import top.continew.admin.system.mapper.DictItemMapper;
import top.continew.admin.system.model.entity.DictItemDO;
import top.continew.admin.system.model.query.DictItemQuery;
import top.continew.admin.system.model.req.DictItemReq;
import top.continew.admin.system.model.resp.DictItemResp;
import top.continew.admin.system.service.DictItemCache;
import top.continew.admin.system.service.DictItemService;
import top.continew.starter.core.autoconfigure.application.ApplicationProperties;
import top.continew.starter.core.enums.BaseEnum;
import top.continew.starter.extension.crud.model.resp.LabelValueResp;

import jakarta.annotation.PostConstruct;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 字典项业务实现
 *
 * @author Charles7c
 * @since 1.2.0
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DictItemServiceImpl extends
    BaseServiceImpl<DictItemMapper, DictItemDO, DictItemResp, DictItemResp, DictItemQuery, DictItemReq>
    implements DictItemService {

    private final ApplicationProperties applicationProperties;
    private final MessageSource messageSource;
    private final TenantExtensionProperties tenantExtensionProperties;
    private final DictItemCache itemCache;
    private Map<String, List<Enum<?>>> enumDicts = Map.of();

    @Override
    public void beforeCreate(DictItemReq req) {
        SharedTranslationGuard.check(req.getLabelEn(), "system:dictItem:create",
            tenantExtensionProperties);
        this.checkValueRepeat(req.getValue(), null, req.getDictId());
    }

    @Override
    protected void afterCreate(DictItemReq req, DictItemDO entity) {
        itemCache.clear();
    }

    @Override
    public void beforeUpdate(DictItemReq req, Long id) {
        SharedTranslationGuard.check(req.getLabelEn(), "system:dictItem:update",
            tenantExtensionProperties);
        this.checkValueRepeat(req.getValue(), id, req.getDictId());
    }

    @Override
    protected void afterUpdate(DictItemReq req, DictItemDO entity) {
        String labelEn = req.getLabelEn();
        if (labelEn != null) {
            baseMapper.lambdaUpdate().eq(DictItemDO::getId, entity.getId())
                .set(DictItemDO::getLabelEn, labelEn.isEmpty() ? null : labelEn).update();
        }
        itemCache.clear();
    }

    @Override
    protected void afterDelete(List<Long> ids) {
        itemCache.clear();
    }

    @Override
    public List<LabelValueResp> listByDictCode(String dictCode) {
        return listByDictCode(dictCode, Locale.SIMPLIFIED_CHINESE);
    }

    @Override
    public List<LabelValueResp> listByDictCode(String dictCode, Locale locale) {
        String code = dictCode.toLowerCase(Locale.ROOT);
        List<Enum<?>> constants = enumDicts.get(code);
        if (constants != null) {
            return constants.stream().<LabelValueResp>map(constant -> {
                BaseEnum<?> item = (BaseEnum<?>) constant;
                String label = messageSource.getMessage(AdminMessages.enumLabel(code, constant,
                    item.getDescription()), locale);
                return new LabelValueResp<>(label, item.getValue(), item.getColor());
            }).toList();
        }
        List<DictItemDO> items = itemCache.get(dictCode,
            () -> baseMapper.listByDictCode(dictCode));
        return items.stream().<LabelValueResp>map(item -> new LabelValueResp<>(
            SupportedLocales.displayLabel(item.getLabel(), item.getLabelEn(), locale),
            item.getValue(), item.getColor())).toList();
    }

    @Override
    public void deleteByDictIds(List<Long> dictIds) {
        if (CollUtil.isEmpty(dictIds)) {
            return;
        }
        baseMapper.lambdaUpdate().in(DictItemDO::getDictId, dictIds).remove();
        itemCache.clear();
    }

    @Override
    public List<String> listEnumDictNames() {
        return enumDicts.keySet().stream().toList();
    }

    /**
     * 检查字典值是否重复
     *
     * @param value  字典值
     * @param id     ID
     * @param dictId 字典 ID
     */
    private void checkValueRepeat(String value, Long id, Long dictId) {
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(DictItemDO::getValue, value)
            .eq(DictItemDO::getDictId, dictId)
            .ne(id != null, DictItemDO::getId, id)
            .exists(), "system.dict.itemValueDuplicate", value);
    }

    /**
     * 启动时仅登记枚举常量，展示对象按请求创建。
     */
    @PostConstruct
    public void init() {
        Map<String, List<Enum<?>>> definitions = new HashMap<>();
        Set<Class<?>> enumClasses =
            ClassUtil.scanPackageBySuper(applicationProperties.getBasePackage(), BaseEnum.class);
        for (Class<?> type : enumClasses) {
            Enum<?>[] constants = (Enum<?>[]) type.getEnumConstants();
            if (ArrayUtil.isNotEmpty(constants)) {
                String code =
                    StrUtil.toUnderlineCase(type.getSimpleName()).toLowerCase(Locale.ROOT);
                definitions.put(code, List.of(constants));
            }
        }
        enumDicts = Map.copyOf(definitions);
        log.debug("枚举字典已缓存到内存：{}", enumDicts.keySet());
    }
}

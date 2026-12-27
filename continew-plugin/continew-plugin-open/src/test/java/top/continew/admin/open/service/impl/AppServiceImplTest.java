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

package top.continew.admin.open.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.open.mapper.AppMapper;
import top.continew.admin.open.model.entity.AppDO;
import top.continew.admin.open.model.req.AppReq;

import jakarta.validation.Validator;

/**
 * 应用业务实现单元测试。
 *
 * <p>覆盖凭证生成、更新路径凭证防覆写与密钥轮换。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class AppServiceImplTest {

    private static final Long APP_ID = 1L;

    private AppMapper appMapper;
    private AppServiceImpl appService;
    private MockedStatic<SpringUtil> springUtilMock;

    @BeforeEach
    void setUp() {
        springUtilMock = mockStatic(SpringUtil.class);
        Validator validator = mock(Validator.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class)).thenReturn(validator);
        appMapper = mock(AppMapper.class);
        appService = new AppServiceImpl();
        ReflectionTestUtils.setField(appService, "baseMapper", appMapper);
        // 父类 getById 经实体类缓存推导类型，mock Mapper 缺代理元数据，预置绕开
        ReflectionTestUtils.setField(appService, "entityClass", AppDO.class);
    }

    @AfterEach
    void tearDown() {
        springUtilMock.close();
    }

    @Test
    void shouldGenerateCredentialsOnCreate() {
        AppReq req = req();

        appService.beforeCreate(req);

        assertNotNull(req.getAccessKey());
        assertEquals(30, req.getAccessKey().length());
        assertNotNull(req.getSecretKey());
        assertNotEquals(req.getAccessKey(), req.getSecretKey());
    }

    @Test
    void shouldClearCredentialsInBeforeUpdate() {
        AppReq req = req();
        req.setAccessKey("forged-ak");
        req.setSecretKey("forged-sk");

        appService.beforeUpdate(req, APP_ID);

        assertNull(req.getAccessKey());
        assertNull(req.getSecretKey());
    }

    @Test
    void shouldKeepCredentialsUnchangedOnUpdate() {
        when(appMapper.selectById(APP_ID)).thenReturn(app("ak-old", "sk-old", "旧名称"));
        AppReq req = req();
        req.setName("新名称");
        req.setAccessKey("forged-ak");
        req.setSecretKey("forged-sk");

        appService.update(req, APP_ID);

        ArgumentCaptor<AppDO> captor = ArgumentCaptor.forClass(AppDO.class);
        verify(appMapper).updateById(captor.capture());
        AppDO updated = captor.getValue();
        assertEquals("新名称", updated.getName());
        assertEquals("ak-old", updated.getAccessKey());
        assertEquals("sk-old", updated.getSecretKey());
    }

    @Test
    void shouldRotateSecretOnlyOnReset() {
        when(appMapper.selectById(APP_ID)).thenReturn(app("ak-old", "sk-old", "应用1"));

        appService.resetSecret(APP_ID);

        ArgumentCaptor<AppDO> captor = ArgumentCaptor.forClass(AppDO.class);
        verify(appMapper).update(captor.capture(), any());
        AppDO partial = captor.getValue();
        assertNotNull(partial.getSecretKey());
        assertNotEquals("sk-old", partial.getSecretKey());
        assertNull(partial.getAccessKey());
    }

    private AppReq req() {
        AppReq req = new AppReq();
        req.setName("应用1");
        return req;
    }

    private AppDO app(String accessKey, String secretKey, String name) {
        AppDO app = new AppDO();
        app.setId(APP_ID);
        app.setAccessKey(accessKey);
        app.setSecretKey(secretKey);
        app.setName(name);
        return app;
    }
}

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

package top.continew.admin.common.base.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.annotation.SaIgnore;
import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import top.continew.starter.auth.satoken.autoconfigure.SaTokenExtensionProperties;
import top.continew.starter.extension.crud.annotation.CrudApi;
import top.continew.starter.extension.crud.annotation.CrudRequestMapping;
import top.continew.starter.extension.crud.enums.Api;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 控制器基类权限校验测试。
 *
 * <p>
 * 覆盖权限码生成与三类不校验入口：带 sign 参数、@SaIgnore、字典接口。带 sign 参数仅代表请求
 * 交由开放接口签名链路处理，本层跳过权限码校验不等同于认证通过；会话与签名校验由
 * SaExtensionInterceptor 及开放接口拦截器负责。
 * </p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class BaseControllerPreHandleTest {

    private final BaseController<?, ?, ?, ?, ?> controller = new BaseController<>();
    private MockedStatic<SaHolder> saHolder;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<SpringUtil> springUtil;
    private SaRequest request;

    @BeforeEach
    void setUp() {
        request = mock(SaRequest.class);
        when(request.getParamNames()).thenReturn(List.of());
        saHolder = mockStatic(SaHolder.class);
        saHolder.when(SaHolder::getRequest).thenReturn(request);
        stpUtil = mockStatic(StpUtil.class);
        SaTokenExtensionProperties properties = new SaTokenExtensionProperties();
        properties.setEnabled(false);
        springUtil = mockStatic(SpringUtil.class);
        springUtil.when(() -> SpringUtil.getBean(SaTokenExtensionProperties.class))
            .thenReturn(properties);
    }

    @AfterEach
    void tearDown() {
        springUtil.close();
        stpUtil.close();
        saHolder.close();
    }

    @Test
    void shouldCheckPermissionBuiltFromControllerPathAndApi() throws Exception {
        controller.preHandle(api("create"), new Object[0], method("create"), DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission("system:demo:create"));
    }

    @Test
    void shouldMapPageApiToListPermission() throws Exception {
        controller.preHandle(api("page"), new Object[0], method("page"), DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission("system:demo:list"));
    }

    @Test
    void shouldMapDeleteAndBatchDeleteApisToDeletePermission() throws Exception {
        controller.preHandle(api("delete"), new Object[0], method("delete"), DemoController.class);
        controller.preHandle(api("batchDelete"), new Object[0], method("batchDelete"),
            DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission("system:demo:delete"),
            times(2));
    }

    @Test
    void shouldMapTreeApiToListPermission() throws Exception {
        controller.preHandle(api("tree"), new Object[0], method("tree"), DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission("system:demo:list"));
    }

    @Test
    void shouldPropagatePermissionException() throws Exception {
        stpUtil.when(() -> StpUtil.checkPermission("system:demo:create"))
            .thenThrow(new IllegalStateException("denied"));
        CrudApi createApi = api("create");
        Method createMethod = method("create");
        Object[] args = new Object[0];

        IllegalStateException exception = assertThrows(IllegalStateException.class,
            () -> controller.preHandle(createApi, args, createMethod, DemoController.class));
        assertEquals("denied", exception.getMessage());
    }

    @Test
    void shouldSkipPermissionWhenSignParameterPresent() throws Exception {
        when(request.getParamNames()).thenReturn(List.of("sign", "timestamp"));

        controller.preHandle(api("create"), new Object[0], method("create"), DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission(anyString()), never());
        springUtil.verify(() -> SpringUtil.getBean(SaTokenExtensionProperties.class), never());
    }

    @Test
    void shouldSkipPermissionForIgnoredMethodAndClass() throws Exception {
        controller.preHandle(api("create"), new Object[0], method("ignored"), DemoController.class);
        controller.preHandle(api("create"), new Object[0], method("create"),
            IgnoredController.class);

        stpUtil.verify(() -> StpUtil.checkPermission(anyString()), never());
    }

    @Test
    void shouldSkipPermissionForDictionaryApis() throws Exception {
        controller.preHandle(api("dict"), new Object[0], method("dict"), DemoController.class);
        controller.preHandle(api("treeDict"), new Object[0], method("treeDict"),
            DemoController.class);

        stpUtil.verify(() -> StpUtil.checkPermission(anyString()), never());
    }

    private static CrudApi api(String methodName) throws Exception {
        return DemoController.class.getDeclaredMethod(methodName).getAnnotation(CrudApi.class);
    }

    private static Method method(String methodName) throws Exception {
        return DemoController.class.getDeclaredMethod(methodName);
    }

    @CrudRequestMapping("/system/demo")
    abstract static class DemoController {

        @CrudApi(Api.CREATE)
        abstract void create();

        @CrudApi(Api.PAGE)
        abstract void page();

        @CrudApi(Api.DELETE)
        abstract void delete();

        @CrudApi(Api.BATCH_DELETE)
        abstract void batchDelete();

        @CrudApi(Api.TREE)
        abstract void tree();

        @CrudApi(Api.DICT)
        abstract void dict();

        @CrudApi(Api.TREE_DICT)
        abstract void treeDict();

        @SaIgnore
        @CrudApi(Api.UPDATE)
        abstract void ignored();
    }

    @SaIgnore
    static class IgnoredController {
    }
}

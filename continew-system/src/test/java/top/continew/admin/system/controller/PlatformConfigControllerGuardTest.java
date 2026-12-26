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

package top.continew.admin.system.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.dev33.satoken.context.SaHolder;
import cn.dev33.satoken.context.model.SaRequest;
import cn.dev33.satoken.stp.StpUtil;
import cn.hutool.extra.spring.SpringUtil;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.context.VerifiedAccount;
import top.continew.admin.common.model.req.CommonStatusUpdateReq;
import top.continew.admin.system.enums.OptionCategoryEnum;
import top.continew.admin.system.model.query.OptionQuery;
import top.continew.admin.system.model.req.OptionReq;
import top.continew.admin.system.model.req.OptionValueResetReq;
import top.continew.admin.system.service.DictItemCache;
import top.continew.admin.system.service.OptionService;
import top.continew.admin.system.service.SmsConfigService;
import top.continew.admin.system.service.StorageService;
import top.continew.starter.auth.satoken.autoconfigure.SaTokenExtensionProperties;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.extension.crud.annotation.CrudApi;
import top.continew.starter.extension.crud.enums.Api;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.lang.reflect.Method;
import java.util.List;

/**
 * 平台共享配置控制器身份守卫与自定义接口测试。
 *
 * <p>直接调用控制器方法与 CRUD 钩子验证守卫语义，不替代真实 Spring MVC 请求链路。继承 CRUD
 * 的接口在 {@code preHandle} 中先执行平台账号守卫，再生成并校验权限码；声明了
 * {@code @SaCheckPermission} 的自定义接口（如参数配置入口）在真实请求中先由认证拦截器执行
 * 功能权限校验，再在方法体内执行平台账号守卫，两者共同构成边界。直接调用自定义接口方法会绕过
 * 认证拦截器，因此本类仅验证不通过守卫时的业务副作用拦截，真实链路顺序由集成测试覆盖。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class PlatformConfigControllerGuardTest {

    private final TenantExtensionProperties properties = new TenantExtensionProperties();
    private final RequestAttributes previousRequest = RequestContextHolder.getRequestAttributes();
    private MockedStatic<SpringUtil> springUtil;
    private MockedStatic<TenantContextHolder> tenantContext;
    private MockedStatic<StpUtil> stpUtil;
    private MockedStatic<SaHolder> saHolder;
    private MockHttpServletRequest request;

    @BeforeEach
    void setUp() {
        properties.setDefaultTenantId(0L);
        SaTokenExtensionProperties saProperties = new SaTokenExtensionProperties();
        saProperties.setEnabled(false);
        springUtil = mockStatic(SpringUtil.class);
        springUtil.when(() -> SpringUtil.getBean(TenantExtensionProperties.class))
            .thenReturn(properties);
        springUtil.when(() -> SpringUtil.getBean(SaTokenExtensionProperties.class))
            .thenReturn(saProperties);
        tenantContext = mockStatic(TenantContextHolder.class);
        tenantContext.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
        stpUtil = mockStatic(StpUtil.class);
        saHolder = mockStatic(SaHolder.class);
        SaRequest saRequest = mock(SaRequest.class);
        when(saRequest.getParamNames()).thenReturn(List.of());
        saHolder.when(SaHolder::getRequest).thenReturn(saRequest);
        request = new MockHttpServletRequest();
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.setRequestAttributes(previousRequest);
        saHolder.close();
        stpUtil.close();
        tenantContext.close();
        springUtil.close();
    }

    @Test
    void ordinaryTenantWithSamePermissionShouldBeRejectedByGuardInDirectCalls()
        throws Exception {
        request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(8L, 9L));
        MenuController menu = new MenuController();
        DictItemCache itemCache = mock(DictItemCache.class);
        DictController dict = new DictController(itemCache);
        DictItemController dictItem = new DictItemController();
        StorageService storageService = mock(StorageService.class);
        StorageController storage = new StorageController();
        ReflectionTestUtils.setField(storage, "baseService", storageService);
        SmsConfigService smsConfigService = mock(SmsConfigService.class);
        SmsConfigController smsConfig = new SmsConfigController();
        ReflectionTestUtils.setField(smsConfig, "baseService", smsConfigService);
        SmsLogController smsLog = new SmsLogController();
        ClientController client = new ClientController();
        Method dummy = dummyMethod();

        assertRejected(() -> menu.preHandle(api(Api.CREATE), new Object[0], dummy,
            MenuController.class), "仅平台账号可执行该操作");
        assertRejected(() -> dict.preHandle(api(Api.PAGE), new Object[0], dummy,
            DictController.class), "仅平台账号可执行该操作");
        assertRejected(() -> dictItem.preHandle(api(Api.PAGE), new Object[0], dummy,
            DictItemController.class), "仅平台账号可执行该操作");
        assertRejected(() -> storage.preHandle(api(Api.PAGE), new Object[0], dummy,
            StorageController.class), "仅平台账号可执行该操作");
        assertRejected(() -> smsConfig.preHandle(api(Api.PAGE), new Object[0], dummy,
            SmsConfigController.class), "仅平台账号可执行该操作");
        assertRejected(() -> smsLog.preHandle(api(Api.EXPORT), new Object[0], dummy,
            SmsLogController.class), "仅平台账号可执行该操作");
        assertRejected(() -> client.preHandle(api(Api.PAGE), new Object[0], dummy,
            ClientController.class), "仅平台账号可执行该操作");

        assertRejected(menu::clearCache, "仅平台账号可执行该操作");
        assertRejected(() -> dict.clearCache("SITE"), "仅平台账号可执行该操作");
        assertRejected(() -> storage.updateStatus(new CommonStatusUpdateReq(), 1L),
            "仅平台账号可执行该操作");
        assertRejected(() -> storage.setDefault(1L), "仅平台账号可执行该操作");
        assertRejected(() -> smsConfig.setDefault(1L), "仅平台账号可执行该操作");
        OptionService optionService = mock(OptionService.class);
        OptionController option = new OptionController(optionService);
        assertRejected(() -> option.list(new OptionQuery()), "仅平台账号可执行该操作");
        assertRejected(() -> option.update(List.of(new OptionReq())), "仅平台账号可执行该操作");
        assertRejected(() -> option.resetValue(new OptionValueResetReq()),
            "仅平台账号可执行该操作");

        stpUtil.verifyNoInteractions();
        verifyNoInteractions(itemCache, storageService, smsConfigService, optionService);
    }

    @Test
    void platformAccountShouldPassGuardThenReachOriginalPermissionChecks() throws Exception {
        request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(8L, 0L));
        Method dummy = dummyMethod();

        new MenuController().preHandle(api(Api.PAGE), new Object[0], dummy,
            MenuController.class);
        new DictController(mock(DictItemCache.class)).preHandle(api(Api.PAGE), new Object[0],
            dummy, DictController.class);
        new DictItemController().preHandle(api(Api.PAGE), new Object[0], dummy,
            DictItemController.class);
        new StorageController().preHandle(api(Api.PAGE), new Object[0], dummy,
            StorageController.class);
        new SmsConfigController().preHandle(api(Api.PAGE), new Object[0], dummy,
            SmsConfigController.class);
        new SmsLogController().preHandle(api(Api.EXPORT), new Object[0], dummy,
            SmsLogController.class);
        new ClientController().preHandle(api(Api.PAGE), new Object[0], dummy,
            ClientController.class);

        stpUtil.verify(() -> StpUtil.checkPermission("system:menu:list"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:dict:list"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:dictItem:list"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:storage:list"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:smsConfig:list"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:smsLog:export"));
        stpUtil.verify(() -> StpUtil.checkPermission("system:client:list"));
    }

    @Test
    void platformAccountShouldReachCustomEndpointSideEffects() {
        request.setAttribute(VerifiedAccount.ATTRIBUTE, new VerifiedAccount(8L, 0L));
        MenuController menu = new MenuController();
        DictItemCache itemCache = mock(DictItemCache.class);
        DictController dict = new DictController(itemCache);
        StorageService storageService = mock(StorageService.class);
        StorageController storage = new StorageController();
        ReflectionTestUtils.setField(storage, "baseService", storageService);
        SmsConfigService smsConfigService = mock(SmsConfigService.class);
        SmsConfigController smsConfig = new SmsConfigController();
        ReflectionTestUtils.setField(smsConfig, "baseService", smsConfigService);
        OptionService optionService = mock(OptionService.class);
        OptionQuery query = new OptionQuery();
        when(optionService.list(any(OptionQuery.class))).thenReturn(List.of());
        OptionController option = new OptionController(optionService);

        try (MockedStatic<CacheUtils> cacheUtils = mockStatic(CacheUtils.class)) {
            menu.clearCache();
            cacheUtils.verify(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX));
        }
        dict.clearCache("SITE");
        verify(itemCache).evict("SITE");
        storage.updateStatus(new CommonStatusUpdateReq(), 1L);
        storage.setDefault(1L);
        verify(storageService).updateStatus(any(CommonStatusUpdateReq.class), any(Long.class));
        verify(storageService).setDefaultStorage(1L);
        smsConfig.setDefault(1L);
        verify(smsConfigService).setDefaultConfig(1L);

        option.list(query);
        option.update(List.of(new OptionReq()));
        option.resetValue(new OptionValueResetReq());
        verify(optionService).list(any(OptionQuery.class));
        verify(optionService).update(any());
        verify(optionService).resetValue(any(OptionValueResetReq.class));
        stpUtil.verify(() -> StpUtil.hasPermission(OptionCategoryEnum.SITE.getPermission("get")));
    }

    private void assertRejected(ThrowingAssertion assertion, String expectedMessage) {
        assertThatThrownBy(assertion::run).isInstanceOf(BusinessException.class)
            .hasMessageContaining(expectedMessage);
    }

    private static Method dummyMethod() throws Exception {
        return PlatformConfigControllerGuardTest.class.getDeclaredMethod("dummyTarget");
    }

    private static CrudApi api(Api value) throws Exception {
        String methodName = Api.EXPORT.equals(value) ? "export" : "page";
        return DummyApi.class.getDeclaredMethod(methodName).getAnnotation(CrudApi.class);
    }

    @SuppressWarnings("unused")
    private void dummyTarget() {
        throw new UnsupportedOperationException("仅作为注解反射目标");
    }

    private interface ThrowingAssertion {

        void run() throws Exception;
    }

    abstract static class DummyApi {

        @CrudApi(Api.PAGE)
        abstract void page();

        @CrudApi(Api.EXPORT)
        abstract void export();
    }
}

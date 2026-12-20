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

package top.continew.admin.auth.service.impl;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import top.continew.admin.auth.config.OnlineUserProperties;
import top.continew.admin.auth.service.SessionActivityService;
import top.continew.admin.auth.support.ClientPolicyCache;
import top.continew.starter.auth.refresh.token.service.RefreshTokenService;
import top.continew.starter.auth.refresh.token.service.SessionQueryService;
import top.continew.starter.auth.refresh.token.service.impl.SessionInvalidationServiceImpl;

/**
 * 在线用户踢出委托会话组件延迟撤销的时机测试。
 *
 * @author Charles7c
 * @since 5.0.0
 */
class OnlineUserRevocationTimingTest {

    private static final Long USER_ID = 11L;

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void shouldNotRevokeWhenTransactionRollsBack() {
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        OnlineUserServiceImpl onlineUserService = new OnlineUserServiceImpl(
            new SessionInvalidationServiceImpl(refreshTokenService),
            mock(SessionQueryService.class), mock(SessionActivityService.class),
            mock(ClientPolicyCache.class), new OnlineUserProperties());
        TransactionSynchronizationManager.initSynchronization();

        onlineUserService.kickOut(USER_ID);
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

        verify(refreshTokenService, never()).revokeByUser(USER_ID);
    }

    @Test
    void shouldDeferUserSessionRevocationUntilAfterCommit() {
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        OnlineUserServiceImpl onlineUserService = new OnlineUserServiceImpl(
            new SessionInvalidationServiceImpl(refreshTokenService),
            mock(SessionQueryService.class), mock(SessionActivityService.class),
            mock(ClientPolicyCache.class), new OnlineUserProperties());
        TransactionSynchronizationManager.initSynchronization();

        onlineUserService.kickOut(USER_ID);

        verify(refreshTokenService, never()).revokeByUser(USER_ID);
        TransactionSynchronizationManager.getSynchronizations()
            .forEach(TransactionSynchronization::afterCommit);
        verify(refreshTokenService).revokeByUser(USER_ID);
    }
}

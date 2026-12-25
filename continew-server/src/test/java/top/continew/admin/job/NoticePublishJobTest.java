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

package top.continew.admin.job;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.extension.conditions.query.LambdaQueryChainWrapper;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.data.mapper.BaseMapper;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 公告发布任务单元测试。
 *
 * <p>覆盖待发布公告的查询、按公告所属租户切换上下文并顺序发布、发布失败整批不更新状态、
 * 租户缺失跳过与状态批量更新；无待发布数据时不触发发布与更新。公告 Mapper 与公告服务经
 * SpringUtil 获取，统一静态模拟，租户切换通过记录执行时上下文验证。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
class NoticePublishJobTest {

    private NoticeMapper noticeMapper;
    private NoticeService noticeService;
    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<TenantUtils> tenantUtilsMock;
    private final AtomicReference<Long> currentTenant = new AtomicReference<>();
    private final List<String> publications = new ArrayList<>();
    private LambdaUpdateChainWrapper<NoticeDO> updateChain;

    @BeforeEach
    void setUp() {
        noticeMapper = mock(NoticeMapper.class);
        noticeService = mock(NoticeService.class);
        springUtilMock = mockStatic(SpringUtil.class);
        springUtilMock.when(() -> SpringUtil.getBean(NoticeMapper.class)).thenReturn(noticeMapper);
        springUtilMock.when(() -> SpringUtil.getBean(NoticeService.class))
            .thenReturn(noticeService);
        tenantUtilsMock = mockStatic(TenantUtils.class);
        tenantUtilsMock.when(() -> TenantUtils.execute(any(Long.class), any(Runnable.class)))
            .thenAnswer(invocation -> {
                Long tenantId = invocation.getArgument(0);
                Runnable task = invocation.getArgument(1);
                currentTenant.set(tenantId);
                try {
                    task.run();
                } finally {
                    currentTenant.set(null);
                }
                return null;
            });
        doAnswer(invocation -> {
            NoticeDO notice = invocation.getArgument(0);
            publications.add(currentTenant.get() + ":" + notice.getId());
            return null;
        }).when(noticeService).publish(any(NoticeDO.class));
    }

    @AfterEach
    void tearDown() {
        tenantUtilsMock.close();
        springUtilMock.close();
    }

    @Test
    void shouldPublishPendingNoticesInTenantOrderAndUpdateStatus() {
        NoticeDO first = notice(9L, NoticeMethodEnum.SYSTEM_MESSAGE);
        NoticeDO second = notice(10L, NoticeMethodEnum.POPUP);
        stubPendingQuery(List.of(first, second));
        stubStatusUpdate(true);
        when(noticeMapper.selectTenantIdById(9L)).thenReturn(5L);
        when(noticeMapper.selectTenantIdById(10L)).thenReturn(6L);

        NoticePublishJob.Scheduler scheduler = new NoticePublishJob.Scheduler();
        scheduler.publishNoticeWithSchedule();

        assertEquals(List.of("5:9", "6:10"), publications);
        tenantUtilsMock.verify(() -> TenantUtils.execute(eq(5L), any(Runnable.class)));
        tenantUtilsMock.verify(() -> TenantUtils.execute(eq(6L), any(Runnable.class)));
        verify(noticeService).publish(first);
        verify(noticeService).publish(second);
        assertEquals(List.of(9L, 10L), capturedPublishedIds());
    }

    @Test
    void shouldPublishPopupOnlyNoticeThroughUnifiedValidation() {
        NoticeDO popupOnly = notice(8L, NoticeMethodEnum.POPUP);
        stubPendingQuery(List.of(popupOnly));
        stubStatusUpdate(true);
        when(noticeMapper.selectTenantIdById(8L)).thenReturn(5L);

        NoticePublishJob.Scheduler scheduler = new NoticePublishJob.Scheduler();
        scheduler.publishNoticeWithSchedule();

        assertEquals(List.of("5:8"), publications);
        verify(noticeService).publish(popupOnly);
        assertEquals(List.of(8L), capturedPublishedIds());
    }

    @Test
    void shouldSkipNoticeWhoseTenantIsMissingWithoutStatusUpdate() {
        NoticeDO missingTenant = notice(8L, NoticeMethodEnum.SYSTEM_MESSAGE);
        stubPendingQuery(List.of(missingTenant));
        when(noticeMapper.selectTenantIdById(8L)).thenReturn(null);

        NoticePublishJob.Scheduler scheduler = new NoticePublishJob.Scheduler();
        scheduler.publishNoticeWithSchedule();

        assertEquals(List.of(), publications);
        verify(noticeService, never()).publish(any());
        verify(noticeMapper, never()).lambdaUpdate();
    }

    @Test
    void shouldPublishOtherNoticesWhenOneTenantMissing() {
        NoticeDO missingTenant = notice(8L, NoticeMethodEnum.SYSTEM_MESSAGE);
        NoticeDO validNotice = notice(9L, NoticeMethodEnum.SYSTEM_MESSAGE);
        stubPendingQuery(List.of(missingTenant, validNotice));
        stubStatusUpdate(true);
        when(noticeMapper.selectTenantIdById(8L)).thenReturn(null);
        when(noticeMapper.selectTenantIdById(9L)).thenReturn(5L);

        NoticePublishJob.Scheduler scheduler = new NoticePublishJob.Scheduler();
        scheduler.publishNoticeWithSchedule();

        assertEquals(List.of("5:9"), publications);
        assertEquals(List.of(9L), capturedPublishedIds());
    }

    @Test
    void shouldNotUpdateStatusWhenPublishFails() {
        NoticeDO first = notice(8L, NoticeMethodEnum.SYSTEM_MESSAGE);
        NoticeDO second = notice(9L, NoticeMethodEnum.SYSTEM_MESSAGE);
        stubPendingQuery(List.of(first, second));
        stubStatusUpdate(true);
        when(noticeMapper.selectTenantIdById(8L)).thenReturn(5L);
        when(noticeMapper.selectTenantIdById(9L)).thenReturn(6L);
        doAnswer(invocation -> {
            publications.add(currentTenant.get() + ":9");
            throw new IllegalStateException("publish failed");
        }).when(noticeService).publish(second);

        NoticePublishJob.Scheduler scheduler = new NoticePublishJob.Scheduler();

        assertThrows(IllegalStateException.class, scheduler::publishNoticeWithSchedule);
        assertEquals(List.of("5:8", "6:9"), publications);
        verify(noticeMapper, never()).lambdaUpdate();
    }

    @Test
    void shouldDoNothingWhenNoPendingNotices() {
        stubPendingQuery(List.of());

        NoticePublishJob.ScheduleJob scheduleJob = new NoticePublishJob.ScheduleJob();
        scheduleJob.publishNoticeWithScheduleJob();

        verify(noticeService, never()).publish(any());
        verify(noticeMapper, never()).lambdaUpdate();
    }

    private NoticeDO notice(Long id, NoticeMethodEnum method) {
        NoticeDO notice = new NoticeDO();
        notice.setId(id);
        notice.setStatus(NoticeStatusEnum.PENDING);
        notice.setNoticeMethods(List.of(method.getValue()));
        return notice;
    }

    /**
     * 桩定待发布公告查询链。
     *
     * @param notices 查询返回的待发布公告列表
     */
    @SuppressWarnings("unchecked")
    private void stubPendingQuery(List<NoticeDO> notices) {
        LambdaQueryChainWrapper<NoticeDO> chain = mock(LambdaQueryChainWrapper.class);
        doReturn(chain).when((BaseMapper<NoticeDO>) noticeMapper).lambdaQuery();
        doReturn(chain).when(chain).eq(any(), any());
        doReturn(chain).when(chain).le(any(), any(LocalDateTime.class));
        when(chain.list()).thenReturn(notices);
    }

    /**
     * 桩定状态批量更新链。
     *
     * @param updateResult 更新终止方法返回值
     */
    @SuppressWarnings("unchecked")
    private void stubStatusUpdate(boolean updateResult) {
        updateChain = mock(LambdaUpdateChainWrapper.class);
        doReturn(updateChain).when((BaseMapper<NoticeDO>) noticeMapper).lambdaUpdate();
        doReturn(updateChain).when(updateChain).set(any(), any());
        doReturn(updateChain).when(updateChain).in(any(), anyCollection());
        when(updateChain.update()).thenReturn(updateResult);
    }

    @SuppressWarnings("unchecked")
    private List<Long> capturedPublishedIds() {
        ArgumentCaptor<Collection<Long>> idsCaptor =
            ArgumentCaptor.forClass(Collection.class);
        verify(updateChain).in(any(), idsCaptor.capture());
        return new ArrayList<>(idsCaptor.getValue());
    }
}

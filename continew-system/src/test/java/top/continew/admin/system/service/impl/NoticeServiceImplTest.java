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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import cn.crane4j.core.support.OperateTemplate;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.extension.conditions.update.LambdaUpdateChainWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.model.req.MessageReq;
import top.continew.admin.system.model.req.NoticeReq;
import top.continew.admin.system.model.resp.notice.NoticeDetailResp;
import top.continew.admin.system.service.MessageService;
import top.continew.admin.system.service.NoticeLogService;
import top.continew.starter.core.exception.BadRequestException;
import top.continew.starter.core.exception.BusinessException;
import top.continew.starter.data.mapper.BaseMapper;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

/**
 * 公告业务单元测试。
 *
 * <p>覆盖创建/更新前钩子的状态推导与已发布保护约束、更新后钩子的定时发布时间
 * 重置与消息发送、删除后钩子的日志清理与发布消息的模板填充。</p>
 *
 * @author Charles7c
 * @since 5.0.0
 */
@ExtendWith(MockitoExtension.class)
class NoticeServiceImplTest {

    private MockedStatic<SpringUtil> springUtilMock;
    private MockedStatic<TenantContextHolder> tenantContextHolderMock;

    @Mock
    private NoticeMapper noticeMapper;
    @Mock
    private NoticeLogService noticeLogService;
    @Mock
    private MessageService messageService;
    @Mock
    private UserMapper userMapper;

    @Spy
    @InjectMocks
    private NoticeServiceImpl noticeService;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(noticeService, "baseMapper", noticeMapper);
        // CheckUtils 的静态块经 SpringUtil 取 Bean 校验器，以本地 Validator 供给
        springUtilMock = mockStatic(SpringUtil.class);
        springUtilMock.when(() -> SpringUtil.getBean(Validator.class))
            .thenReturn(Validation.buildDefaultValidatorFactory().getValidator());
        OperateTemplate operateTemplate = mock(OperateTemplate.class);
        springUtilMock.when(() -> SpringUtil.getBean(OperateTemplate.class))
            .thenReturn(operateTemplate);
        tenantContextHolderMock = mockStatic(TenantContextHolder.class);
        tenantContextHolderMock.when(TenantContextHolder::getTenantId).thenReturn(0L);
        tenantContextHolderMock.when(TenantContextHolder::isTenantEnabled).thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        tenantContextHolderMock.close();
        springUtilMock.close();
    }

    @Test
    void shouldKeepDraftStatusWhenCreatingDraft() {
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.DRAFT);
        req.setIsTiming(true);

        noticeService.beforeCreate(req);

        assertEquals(NoticeStatusEnum.DRAFT, req.getStatus());
        assertNull(req.getPublishTime());
    }

    @Test
    void shouldMarkPendingWhenCreatingTimedNotice() {
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.DRAFT);
        req.setIsTiming(true);
        req.setStatus(NoticeStatusEnum.PUBLISHED);

        noticeService.beforeCreate(req);

        assertEquals(NoticeStatusEnum.PENDING, req.getStatus());
        assertNull(req.getPublishTime());
    }

    @Test
    void shouldMarkPublishedWithPublishTimeWhenCreatingImmediateNotice() {
        NoticeReq req = newNoticeReq();
        // 表单提交「发布」意图时状态非草稿，终态由 isTiming 推导
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);

        noticeService.beforeCreate(req);

        assertEquals(NoticeStatusEnum.PUBLISHED, req.getStatus());
        assertNotNull(req.getPublishTime());
    }

    @Test
    void shouldRejectStatusChangeAfterPublished() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.DRAFT);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));

        BusinessException exception = assertThrows(BusinessException.class,
            () -> noticeService.beforeUpdate(req, 1L));
        assertEquals("公告已发布，不允许修改状态", exception.getMessage());
    }

    @Test
    void shouldRejectTimingChangeAfterPublished() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, true, NoticeScopeEnum.ALL);
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setPublishTime(oldNotice.getPublishTime());

        BusinessException exception = assertThrows(BusinessException.class,
            () -> noticeService.beforeUpdate(req, 1L));
        assertEquals("公告已发布，不允许修改定时发布信息", exception.getMessage());
    }

    @Test
    void shouldRejectNoticeUsersChangeForUserScopeAfterPublished() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        oldNotice.setNoticeUsers(List.of("u1"));
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of("u2"));
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setPublishTime(oldNotice.getPublishTime());

        BusinessException exception = assertThrows(BusinessException.class,
            () -> noticeService.beforeUpdate(req, 1L));
        assertEquals("公告已发布，不允许修改通知用户", exception.getMessage());
    }

    @Test
    void shouldRejectNoticeMethodsChangeAfterPublished() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeMethods(List.of(NoticeMethodEnum.POPUP.getValue()));
        req.setPublishTime(oldNotice.getPublishTime());

        BusinessException exception = assertThrows(BusinessException.class,
            () -> noticeService.beforeUpdate(req, 1L));
        assertEquals("公告已发布，不允许修改通知方式", exception.getMessage());
    }

    @Test
    void shouldKeepPublishedFieldsWhenUpdatingPublishedNotice() {
        LocalDateTime publishTime = LocalDateTime.now();
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        oldNotice.setPublishTime(publishTime);
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setPublishTime(publishTime.plusDays(1));

        noticeService.beforeUpdate(req, 1L);

        assertEquals(publishTime, req.getPublishTime());
    }

    @Test
    void shouldMarkPendingWhenDraftUpgradedToTimedPublish() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.ALL);
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(true);

        noticeService.beforeUpdate(req, 1L);

        assertEquals(NoticeStatusEnum.PENDING, req.getStatus());
    }

    @Test
    void shouldResetResidualPublishTimeAfterNonTimedPendingUpdate() {
        // 非已发布且非定时的公告残留 publishTime 时，更新后钩子须清空该字段
        NoticeDO entity = oldNotice(NoticeStatusEnum.PENDING, false, NoticeScopeEnum.ALL);
        entity.setId(7L);
        entity.setPublishTime(LocalDateTime.now());
        LambdaUpdateChainWrapper<NoticeDO> update = mock(LambdaUpdateChainWrapper.class);
        doReturn(update).when((BaseMapper) noticeMapper).lambdaUpdate();
        doReturn(update).when(update).set(any(), any());
        doReturn(update).when(update).eq(any(), any());
        when(update.update()).thenReturn(true);
        NoticeReq req = newNoticeReq();

        noticeService.afterUpdate(req, entity);

        verify(noticeMapper).lambdaUpdate();
        verifyNoInteractions(messageService);
    }

    @Test
    void shouldSendMessagesAfterImmediatePublishUpdate() {
        NoticeDO entity = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        entity.setId(7L);
        entity.setNoticeUsers(List.of("1", "2"));
        entity.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(1L, 2L));
        when(noticeMapper.selectById(7L)).thenReturn(entity);
        NoticeReq req = newNoticeReq();

        noticeService.afterUpdate(req, entity);

        verify(messageService).add(any(MessageReq.class), eq(List.of("1", "2")));
    }

    @Test
    void shouldNotSendMessagesWhenDraftUpdated() {
        NoticeDO entity = oldNotice(NoticeStatusEnum.DRAFT, true, NoticeScopeEnum.ALL);
        entity.setId(7L);
        NoticeReq req = newNoticeReq();

        noticeService.afterUpdate(req, entity);

        verify(messageService, never()).add(any(MessageReq.class), anyList());
        verify(noticeMapper, never()).lambdaUpdate();
    }

    @Test
    void shouldDeleteNoticeLogsAfterDelete() {
        noticeService.afterDelete(List.of(3L, 4L));

        verify(noticeLogService).deleteByNoticeIds(List.of(3L, 4L));
    }

    @Test
    void shouldSendFormattedMessageOnPublish() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setId(9L);
        notice.setTitle("系统维护");
        notice.setNoticeUsers(List.of("1"));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(1L));
        when(noticeMapper.selectById(9L)).thenReturn(notice);

        noticeService.publish(notice);

        ArgumentCaptor<MessageReq> captor = ArgumentCaptor.forClass(MessageReq.class);
        verify(messageService).add(captor.capture(), eq(List.of("1")));
        MessageReq message = captor.getValue();
        assertEquals("您有一条新的公告", message.getTitle());
        assertEquals("公告《系统维护》已发布，请及时查看。", message.getContent());
        assertEquals("/user/notice?id=9", message.getPath());
    }

    @Test
    void shouldCanonicalizeRecipientsAndPersistBeforePublish() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setId(9L);
        notice.setTitle("定时公告");
        notice.setNoticeUsers(List.of(" 02 ", "1", "+2"));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(2L, 1L));
        when(noticeMapper.selectById(9L)).thenReturn(notice);

        noticeService.publish(notice);

        ArgumentCaptor<NoticeDO> updateCaptor = ArgumentCaptor.forClass(NoticeDO.class);
        verify(noticeMapper).updateById(updateCaptor.capture());
        assertEquals(9L, updateCaptor.getValue().getId());
        assertEquals(List.of("2", "1"), updateCaptor.getValue().getNoticeUsers());
        assertEquals(List.of("2", "1"), notice.getNoticeUsers());
        verify(messageService).add(any(MessageReq.class), eq(List.of("2", "1")));
    }

    @Test
    void shouldRejectMalformedRecipientDuringPublishBeforeUserQuery() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setId(9L);
        notice.setNoticeUsers(List.of(" 1 ", "not-a-number"));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.publish(notice));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户", exception.getMessage());
        verifyNoInteractions(userMapper, messageService);
    }

    @Test
    void shouldRejectAllScopeNoticeWithRecipientsBeforePublishing() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        notice.setNoticeUsers(List.of("1"));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.publish(notice));

        assertEquals("选择全部用户时不允许指定通知用户", exception.getMessage());
        verifyNoInteractions(messageService);
    }

    @Test
    void shouldRejectUserScopeNoticeWhenRecipientsEmpty() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setNoticeUsers(List.of());

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.publish(notice));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户", exception.getMessage());
        verifyNoInteractions(messageService, userMapper);
    }

    @Test
    void shouldRejectMalformedRecipientBeforeQueryingUsers() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setNoticeUsers(List.of("1", "u2"));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.publish(notice));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户", exception.getMessage());
        verifyNoInteractions(messageService, userMapper);
    }

    @Test
    void shouldRejectBatchWhenAnyRecipientDoesNotBelongToCurrentTenant() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        notice.setNoticeUsers(List.of("1", "2"));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(1L));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.publish(notice));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户", exception.getMessage());
        verifyNoInteractions(messageService);
    }

    @Test
    void shouldRejectCreateWhenUserRecipientsInvalid() {
        NoticeReq req = newNoticeReq();
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of("1", "2"));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L))).thenReturn(List.of(1L));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.beforeCreate(req));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户", exception.getMessage());
        verifyNoInteractions(noticeMapper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldCanonicalizeAndDeduplicateRecipientsBeforeCreate() {
        NoticeReq req = newNoticeReq();
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of(" 2 ", "01", "2", "+1", " 1 "));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(2L, 1L));

        noticeService.beforeCreate(req);

        assertEquals(List.of("2", "1"), req.getNoticeUsers());
        ArgumentCaptor<Collection<Long>> idsCaptor = ArgumentCaptor.forClass(Collection.class);
        verify(userMapper).selectIdsByIdsAndTenantId(idsCaptor.capture(), eq(0L));
        assertEquals(List.of(2L, 1L), List.copyOf(idsCaptor.getValue()));
    }

    @Test
    void shouldRejectNonPositiveRecipientsBeforeCreate() {
        NoticeReq req = newNoticeReq();
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of("0"));

        BadRequestException zeroException = assertThrows(BadRequestException.class,
            () -> noticeService.beforeCreate(req));
        req.setNoticeUsers(List.of("-1"));
        BadRequestException negativeException = assertThrows(BadRequestException.class,
            () -> noticeService.beforeCreate(req));

        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户",
            zeroException.getMessage());
        assertEquals("公告通知用户包含无效、已删除或不属于当前租户的用户",
            negativeException.getMessage());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldCanonicalizeAndDeduplicateRecipientsBeforeUpdate() {
        stubOldNotice(oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.USER));
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.DRAFT);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of(" 01 ", "1", "+2", "02"));
        when(userMapper.selectIdsByIdsAndTenantId(anyCollection(), eq(0L)))
            .thenReturn(List.of(1L, 2L));

        noticeService.beforeUpdate(req, 1L);

        assertEquals(List.of("1", "2"), req.getNoticeUsers());
    }

    @Test
    void shouldAllowPublishedRecipientCanonicalEquivalentAndWriteBack() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        oldNotice.setNoticeUsers(List.of("1", "2"));
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of(" 01 ", "2", "+1"));
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setPublishTime(oldNotice.getPublishTime());

        noticeService.beforeUpdate(req, 1L);

        assertEquals(List.of("1", "2"), req.getNoticeUsers());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldCanonicalizePublishedUserRecipientsWithoutExistenceCheck() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        oldNotice.setNoticeUsers(List.of(" 02 ", "1", "+2"));
        stubOldNotice(oldNotice);
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.USER);
        req.setNoticeUsers(List.of("2", "01"));
        req.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        req.setPublishTime(oldNotice.getPublishTime());

        noticeService.beforeUpdate(req, 1L);

        assertEquals(List.of("2", "1"), req.getNoticeUsers());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldNormalizeAllScopeRecipientsToEmptyBeforeCreate() {
        NoticeReq req = newNoticeReq();
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeUsers(null);
        req.setStatus(NoticeStatusEnum.DRAFT);

        noticeService.beforeCreate(req);

        assertEquals(List.of(), req.getNoticeUsers());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldNormalizeAllScopeRecipientsToEmptyBeforeUpdate() {
        stubOldNotice(oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.USER));
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.DRAFT);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeUsers(null);

        noticeService.beforeUpdate(req, 1L);

        assertEquals(List.of(), req.getNoticeUsers());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldClearResidualRecipientsWhenUpdatingPublishedAllScope() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        oldNotice.setNoticeUsers(List.of("1", "2"));
        stubOldNotice(oldNotice);
        NoticeReq omittedReq = publishedAllReq(oldNotice);
        NoticeReq echoedReq = publishedAllReq(oldNotice);
        echoedReq.setNoticeUsers(List.of(" 01 ", "2"));

        noticeService.beforeUpdate(omittedReq, 1L);
        noticeService.beforeUpdate(echoedReq, 1L);

        assertEquals(List.of(), omittedReq.getNoticeUsers());
        assertEquals(List.of(), echoedReq.getNoticeUsers());
        verifyNoInteractions(userMapper);
    }

    @Test
    void shouldRejectUnexpectedRecipientsWhenUpdatingPublishedAllScope() {
        NoticeDO oldNotice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        oldNotice.setNoticeUsers(List.of("1", "2"));
        stubOldNotice(oldNotice);
        NoticeReq req = publishedAllReq(oldNotice);
        req.setNoticeUsers(List.of("1", "3"));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.beforeUpdate(req, 1L));

        assertEquals("选择全部用户时不允许指定通知用户", exception.getMessage());
    }

    @Test
    void shouldNormalizeAllScopeRecipientsToEmptyBeforePublish() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        notice.setId(9L);
        notice.setNoticeUsers(null);
        when(noticeMapper.selectById(9L)).thenReturn(notice);

        noticeService.publish(notice);

        ArgumentCaptor<NoticeDO> updateCaptor = ArgumentCaptor.forClass(NoticeDO.class);
        verify(noticeMapper).updateById(updateCaptor.capture());
        assertEquals(List.of(), updateCaptor.getValue().getNoticeUsers());
        assertEquals(List.of(), notice.getNoticeUsers());
        verify(messageService).add(any(MessageReq.class), eq(List.<String>of()));
    }

    @Test
    void shouldRejectUpdateWhenAllScopeSpecifiesRecipients() {
        stubOldNotice(oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.ALL));
        NoticeReq req = newNoticeReq();
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeUsers(List.of("1"));

        BadRequestException exception = assertThrows(BadRequestException.class,
            () -> noticeService.beforeUpdate(req, 1L));

        assertEquals("选择全部用户时不允许指定通知用户", exception.getMessage());
    }

    @Test
    void shouldSkipPublishWhenSystemMessageMethodAbsent() {
        NoticeDO notice = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        notice.setNoticeMethods(List.of(NoticeMethodEnum.POPUP.getValue()));
        when(noticeMapper.selectById(1L)).thenReturn(notice);

        noticeService.publish(notice);

        verifyNoInteractions(messageService);
    }

    @Test
    void shouldReturnDetailOnlyForPublishedNoticeVisibleToUser() {
        NoticeDO draft = oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.ALL);
        draft.setTitle("草稿");
        NoticeDO pending = oldNotice(NoticeStatusEnum.PENDING, false, NoticeScopeEnum.ALL);
        NoticeDO userScoped = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        userScoped.setNoticeUsers(List.of("2"));
        NoticeDO allPublished = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        allPublished.setTitle("已发布");
        NoticeDO ownPublished = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        ownPublished.setTitle("指定用户");
        ownPublished.setNoticeUsers(List.of("1"));
        when(noticeMapper.selectById(1L)).thenReturn(draft, pending, userScoped, allPublished,
            ownPublished);

        assertNull(noticeService.getForUser(1L, 1L));
        assertNull(noticeService.getForUser(1L, 1L));
        assertNull(noticeService.getForUser(1L, 1L));
        NoticeDetailResp allDetail = noticeService.getForUser(1L, 1L);
        assertNotNull(allDetail);
        assertEquals("已发布", allDetail.getTitle());
        NoticeDetailResp ownDetail = noticeService.getForUser(1L, 1L);
        assertNotNull(ownDetail);
        assertEquals("指定用户", ownDetail.getTitle());
    }

    @Test
    void shouldReturnNullWhenNoticeVisibilityTargetMissing() {
        assertNull(noticeService.getForUser(null, 1L));
        assertNull(noticeService.getForUser(1L, null));
        verifyNoInteractions(noticeMapper);
    }

    @Test
    void shouldRejectNoticeWithoutExplicitAllScope() {
        NoticeDO published = oldNotice(NoticeStatusEnum.PUBLISHED, false, null);
        when(noticeMapper.selectById(1L)).thenReturn(published);

        assertNull(noticeService.getForUser(1L, 1L));
    }

    @Test
    void shouldSkipReadLogWhenRowLockMissing() {
        when(noticeMapper.selectIdByIdForUpdate(1L)).thenReturn(null);

        noticeService.readNotice(1L, 1L);

        verify(noticeMapper, never()).selectById(any());
        verifyNoInteractions(noticeLogService);
    }

    @Test
    void shouldSkipReadNoticeWhenTargetMissing() {
        noticeService.readNotice(null, 1L);
        noticeService.readNotice(1L, null);

        verifyNoInteractions(noticeMapper, noticeLogService);
    }

    @Test
    void shouldWriteReadLogOnlyForVisibleNotice() {
        NoticeDO draft = oldNotice(NoticeStatusEnum.DRAFT, false, NoticeScopeEnum.ALL);
        NoticeDO otherUser = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.USER);
        otherUser.setNoticeUsers(List.of("2"));
        NoticeDO visible = oldNotice(NoticeStatusEnum.PUBLISHED, false, NoticeScopeEnum.ALL);
        when(noticeMapper.selectIdByIdForUpdate(1L)).thenReturn(1L, 1L, 1L);
        when(noticeMapper.selectById(1L)).thenReturn(draft, otherUser, visible);

        noticeService.readNotice(1L, 1L);
        noticeService.readNotice(1L, 1L);
        verifyNoInteractions(noticeLogService);

        noticeService.readNotice(1L, 1L);

        verify(noticeLogService).add(List.of(1L), 1L);
    }

    private NoticeReq newNoticeReq() {
        return new NoticeReq();
    }

    private NoticeReq publishedAllReq(NoticeDO oldNotice) {
        NoticeReq req = newNoticeReq();
        req.setStatus(NoticeStatusEnum.PUBLISHED);
        req.setIsTiming(false);
        req.setNoticeScope(NoticeScopeEnum.ALL);
        req.setNoticeMethods(oldNotice.getNoticeMethods());
        req.setPublishTime(oldNotice.getPublishTime());
        return req;
    }

    private NoticeDO oldNotice(NoticeStatusEnum status, boolean isTiming, NoticeScopeEnum scope) {
        NoticeDO notice = new NoticeDO();
        notice.setId(1L);
        notice.setStatus(status);
        notice.setIsTiming(isTiming);
        notice.setNoticeScope(scope);
        notice.setNoticeMethods(List.of(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()));
        notice.setPublishTime(LocalDateTime.now());
        return notice;
    }

    private void stubOldNotice(NoticeDO oldNotice) {
        when(noticeMapper.selectById(1L)).thenReturn(oldNotice);
    }
}

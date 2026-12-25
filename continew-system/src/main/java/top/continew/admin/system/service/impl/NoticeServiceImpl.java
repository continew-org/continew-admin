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

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.config.TenantExtensionProperties;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.MessageTemplateEnum;
import top.continew.admin.system.enums.MessageTypeEnum;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.model.query.NoticeQuery;
import top.continew.admin.system.model.req.MessageReq;
import top.continew.admin.system.model.req.NoticeReq;
import top.continew.admin.system.model.resp.dashboard.DashboardNoticeResp;
import top.continew.admin.system.model.resp.notice.NoticeDetailResp;
import top.continew.admin.system.model.resp.notice.NoticeResp;
import top.continew.admin.system.service.MessageService;
import top.continew.admin.system.service.NoticeLogService;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.extension.tenant.context.TenantContextHolder;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 公告业务实现
 *
 * @author Charles7c
 * @since 1.1.0
 */
@Service
@RequiredArgsConstructor
public class NoticeServiceImpl extends
    BaseServiceImpl<NoticeMapper, NoticeDO, NoticeResp, NoticeDetailResp, NoticeQuery, NoticeReq>
    implements NoticeService {

    private static final ThreadLocal<Boolean> REPUBLISHING = new ThreadLocal<>();

    private final NoticeLogService noticeLogService;
    private final MessageService messageService;
    private final UserMapper userMapper;

    @Override
    public PageResp<NoticeResp> page(NoticeQuery query, PageQuery pageQuery) {
        IPage<NoticeResp> page =
            baseMapper.selectNoticePage(new Page<>(pageQuery.getPage(), pageQuery
                .getSize()), query);
        PageResp<NoticeResp> pageResp = PageResp.build(page);
        pageResp.getList().forEach(this::fill);
        return pageResp;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(NoticeReq req, Long id) {
        NoticeDO oldNotice = id == null ? null : super.getById(id, false);
        if (oldNotice != null && NoticeStatusEnum.PUBLISHED.equals(oldNotice.getStatus())) {
            REPUBLISHING.set(Boolean.TRUE);
        }
        try {
            super.update(req, id);
        } finally {
            REPUBLISHING.remove();
        }
    }

    @Override
    public void beforeCreate(NoticeReq req) {
        req.setNoticeUsers(validateNoticeRecipients(req.getNoticeScope(), req.getNoticeUsers()));
        if (!NoticeStatusEnum.DRAFT.equals(req.getStatus())) {
            if (Boolean.TRUE.equals(req.getIsTiming())) {
                // 待发布
                req.setStatus(NoticeStatusEnum.PENDING);
            } else {
                // 已发布
                req.setStatus(NoticeStatusEnum.PUBLISHED);
                req.setPublishTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
            }
        }
    }

    @Override
    public void afterCreate(NoticeReq req, NoticeDO entity) {
        // 发送消息
        if (NoticeStatusEnum.PUBLISHED.equals(entity.getStatus())) {
            this.publish(entity);
        }
    }

    @Override
    public void beforeUpdate(NoticeReq req, Long id) {
        NoticeDO oldNotice = super.getById(id, false);
        AdminMessages.reject(oldNotice == null, "system.notice.unavailable");
        switch (oldNotice.getStatus()) {
            case PUBLISHED -> {
                AdminMessages.check(ObjectUtil.notEqual(req.getStatus(), oldNotice.getStatus()),
                    "system.notice.publishedStatus");
                AdminMessages.check(ObjectUtil.notEqual(req.getIsTiming(), oldNotice.getIsTiming()),
                    "system.notice.publishedSchedule");
                AdminMessages.check(
                    ObjectUtil.notEqual(req.getNoticeScope(), oldNotice.getNoticeScope()),
                    "system.notice.publishedScope");
                if (NoticeScopeEnum.USER.equals(oldNotice.getNoticeScope())) {
                    AdminMessages.check(
                        !areRecipientsEquivalent(req.getNoticeUsers(), oldNotice
                            .getNoticeUsers()),
                        "system.notice.publishedUsers");
                    req.setNoticeUsers(canonicalizeRecipients(oldNotice.getNoticeUsers()));
                } else if (NoticeScopeEnum.ALL.equals(oldNotice.getNoticeScope())) {
                    AdminMessages.reject(CollUtil.isNotEmpty(req.getNoticeUsers())
                        && !areRecipientsEquivalent(req.getNoticeUsers(), oldNotice
                            .getNoticeUsers()),
                        "system.notice.usersNotAllowed");
                    req.setNoticeUsers(List.of());
                } else {
                    req.setNoticeUsers(validateNoticeRecipients(oldNotice.getNoticeScope(),
                        req.getNoticeUsers()));
                }
                AdminMessages.check(!CollUtil.isEqualList(req.getNoticeMethods(), oldNotice
                    .getNoticeMethods()), "system.notice.publishedMethods");
                // 修正定时发布信息
                if (Boolean.TRUE.equals(oldNotice.getIsTiming())) {
                    AdminMessages.check(
                        ObjectUtil.notEqual(req.getPublishTime(), oldNotice.getPublishTime()),
                        "system.notice.publishedSchedule");
                }
                req.setPublishTime(oldNotice.getPublishTime());
            }
            case DRAFT, PENDING -> {
                // 已发布
                if (NoticeStatusEnum.PUBLISHED.equals(req.getStatus())) {
                    if (Boolean.TRUE.equals(req.getIsTiming())) {
                        // 待发布
                        req.setStatus(NoticeStatusEnum.PENDING);
                    } else {
                        // 已发布
                        req.setStatus(NoticeStatusEnum.PUBLISHED);
                        req.setPublishTime(LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID));
                    }
                }
                req.setNoticeUsers(validateNoticeRecipients(req.getNoticeScope(),
                    req.getNoticeUsers()));
            }
            default -> throw new IllegalArgumentException("状态无效");
        }
    }

    @Override
    public void afterUpdate(NoticeReq req, NoticeDO entity) {
        // 重置定时发布时间
        if (!NoticeStatusEnum.PUBLISHED.equals(entity.getStatus()) && Boolean.FALSE.equals(entity
            .getIsTiming()) && entity.getPublishTime() != null) {
            baseMapper.lambdaUpdate().set(NoticeDO::getPublishTime, null)
                .eq(NoticeDO::getId, entity.getId()).update();
        }
        // 发送消息
        if (Boolean.FALSE.equals(entity.getIsTiming())
            && NoticeStatusEnum.PUBLISHED.equals(entity.getStatus())) {
            if (Boolean.TRUE.equals(REPUBLISHING.get())) {
                this.republishExisting(entity);
            } else {
                this.publish(entity);
            }
        }
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            return;
        }
        List<Long> targetIds = ids.stream().filter(Objects::nonNull).distinct().toList();
        List<NoticeDO> notices = baseMapper.selectByIds(targetIds);
        AdminMessages.reject(notices.size() != targetIds.size(), "system.notice.unavailable");
    }

    @Override
    public void afterDelete(List<Long> ids) {
        // 删除公告日志
        noticeLogService.deleteByNoticeIds(ids);
    }

    @Override
    public void publish(NoticeDO notice) {
        List<String> noticeUsers =
            validateNoticeRecipients(notice.getNoticeScope(), notice.getNoticeUsers());
        AdminMessages.reject(
            notice.getId() == null || baseMapper.selectById(notice.getId()) == null,
            "system.notice.unavailable");
        this.persistCanonicalRecipients(notice, noticeUsers);
        this.sendMessage(notice, noticeUsers);
    }

    private void republishExisting(NoticeDO notice) {
        AdminMessages.reject(
            notice.getId() == null || baseMapper.selectById(notice.getId()) == null,
            "system.notice.unavailable");
        List<String> noticeUsers =
            normalizeExistingRecipients(notice.getNoticeScope(), notice.getNoticeUsers());
        this.persistCanonicalRecipients(notice, noticeUsers);
        this.sendMessage(notice, noticeUsers);
    }

    private void persistCanonicalRecipients(NoticeDO notice, List<String> noticeUsers) {
        if (!Objects.equals(noticeUsers, notice.getNoticeUsers())) {
            NoticeDO canonicalUsers = new NoticeDO();
            canonicalUsers.setId(notice.getId());
            canonicalUsers.setNoticeUsers(noticeUsers);
            baseMapper.updateById(canonicalUsers);
            notice.setNoticeUsers(noticeUsers);
        }
    }

    private void sendMessage(NoticeDO notice, List<String> noticeUsers) {
        List<Integer> noticeMethods = notice.getNoticeMethods();
        if (CollUtil.isNotEmpty(noticeMethods)
            && noticeMethods.contains(NoticeMethodEnum.SYSTEM_MESSAGE.getValue())) {
            MessageTemplateEnum template = MessageTemplateEnum.NOTICE_PUBLISH;
            MessageReq req = new MessageReq(MessageTypeEnum.SYSTEM);
            req.setTitle(template.getTitle());
            req.setContent(template.getContent().formatted(notice.getTitle()));
            req.setPath(template.getPath().formatted(notice.getId()));
            // 新增消息
            messageService.add(req, noticeUsers);
        }
    }

    private List<String> validateNoticeRecipients(NoticeScopeEnum scope,
        List<String> noticeUsers) {
        if (NoticeScopeEnum.ALL.equals(scope)) {
            AdminMessages.reject(CollUtil.isNotEmpty(noticeUsers), "system.notice.usersNotAllowed");
            return List.of();
        }
        if (!NoticeScopeEnum.USER.equals(scope)) {
            return noticeUsers;
        }
        List<String> normalizedUsers = canonicalizeRecipients(noticeUsers);
        Set<Long> userIds = new LinkedHashSet<>();
        for (String normalizedUser : normalizedUsers) {
            userIds.add(Long.parseLong(normalizedUser));
        }
        Long tenantId = currentTenantId();
        List<Long> existingIds = ObjectUtil.defaultIfNull(userMapper
            .selectIdsByIdsAndTenantId(userIds, tenantId), List.of());
        AdminMessages.reject(existingIds.size() != userIds.size()
            || !existingIds.containsAll(userIds), "system.notice.recipientsInvalid");
        return normalizedUsers;
    }

    private List<String> normalizeExistingRecipients(NoticeScopeEnum scope,
        List<String> noticeUsers) {
        if (NoticeScopeEnum.ALL.equals(scope)) {
            AdminMessages.reject(CollUtil.isNotEmpty(noticeUsers), "system.notice.usersNotAllowed");
            return List.of();
        }
        if (!NoticeScopeEnum.USER.equals(scope)) {
            return noticeUsers;
        }
        return canonicalizeRecipients(noticeUsers);
    }

    private List<String> canonicalizeRecipients(List<String> noticeUsers) {
        AdminMessages.reject(CollUtil.isEmpty(noticeUsers), "system.notice.recipientsInvalid");
        Set<Long> userIds = new LinkedHashSet<>();
        for (String noticeUser : noticeUsers) {
            Long userId = parseRecipientId(noticeUser);
            AdminMessages.reject(userId == null, "system.notice.recipientsInvalid");
            userIds.add(userId);
        }
        List<String> normalizedUsers = new ArrayList<>(userIds.size());
        for (Long userId : userIds) {
            normalizedUsers.add(userId.toString());
        }
        return normalizedUsers;
    }

    private boolean areRecipientsEquivalent(List<String> left, List<String> right) {
        Set<String> leftCanonical = canonicalRecipientSet(left);
        Set<String> rightCanonical = canonicalRecipientSet(right);
        if (leftCanonical != null && rightCanonical != null) {
            return leftCanonical.equals(rightCanonical);
        }
        return ObjectUtil.isEmpty(CollUtil.disjunction(left, right));
    }

    private Set<String> canonicalRecipientSet(List<String> noticeUsers) {
        if (CollUtil.isEmpty(noticeUsers)) {
            return Set.of();
        }
        Set<String> canonical = new LinkedHashSet<>();
        for (String noticeUser : noticeUsers) {
            Long userId = parseRecipientId(noticeUser);
            if (userId == null) {
                return null;
            }
            canonical.add(userId.toString());
        }
        return canonical;
    }

    private static Long parseRecipientId(String noticeUser) {
        String userIdText = StrUtil.trim(noticeUser);
        if (StrUtil.isBlank(userIdText)) {
            return null;
        }
        try {
            long userId = Long.parseLong(userIdText);
            return userId > 0 ? userId : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Long currentTenantId() {
        Long tenantId = TenantContextHolder.getTenantId();
        if (tenantId != null) {
            return tenantId;
        }
        AdminMessages.check(TenantContextHolder.isTenantEnabled(),
            "system.dataPermission.contextMissing");
        TenantExtensionProperties properties = SpringUtil
            .getBean(TenantExtensionProperties.class);
        return properties != null && properties.getDefaultTenantId() != null
            ? properties.getDefaultTenantId() : 0L;
    }

    @Override
    public List<Long> listUnreadIdsByUserId(NoticeMethodEnum method, Long userId) {
        return baseMapper.selectUnreadIdsByUserId(method != null ? method.getValue() : null,
            userId);
    }

    @Override
    public NoticeDetailResp getForUser(Long id, Long userId) {
        NoticeDO notice = selectVisibleNotice(id, userId);
        if (notice == null) {
            return null;
        }
        NoticeDetailResp detail = BeanUtil.toBean(notice, NoticeDetailResp.class);
        this.fill(detail);
        return detail;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void readNotice(Long id, Long userId) {
        if (id == null || userId == null) {
            return;
        }
        if (baseMapper.selectIdByIdForUpdate(id) == null) {
            return;
        }
        NoticeDO notice = baseMapper.selectById(id);
        if (!isVisibleNotice(notice, userId)) {
            return;
        }
        noticeLogService.add(List.of(userId), id);
    }

    private NoticeDO selectVisibleNotice(Long id, Long userId) {
        if (id == null || userId == null) {
            return null;
        }
        NoticeDO notice = baseMapper.selectById(id);
        return isVisibleNotice(notice, userId) ? notice : null;
    }

    private boolean isVisibleNotice(NoticeDO notice, Long userId) {
        if (notice == null || !NoticeStatusEnum.PUBLISHED.equals(notice.getStatus())) {
            return false;
        }
        if (NoticeScopeEnum.ALL.equals(notice.getNoticeScope())) {
            return true;
        }
        if (!NoticeScopeEnum.USER.equals(notice.getNoticeScope())
            || CollUtil.isEmpty(notice.getNoticeUsers())) {
            return false;
        }
        String targetUserId = userId.toString();
        return notice.getNoticeUsers().stream()
            .map(NoticeServiceImpl::parseRecipientId)
            .filter(Objects::nonNull)
            .map(Object::toString)
            .anyMatch(targetUserId::equals);
    }

    @Override
    public List<DashboardNoticeResp> listDashboard() {
        Long userId = UserContextHolder.getUserId();
        return baseMapper.selectDashboardList(userId);
    }
}

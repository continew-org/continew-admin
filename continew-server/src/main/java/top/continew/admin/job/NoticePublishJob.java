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

import cn.hutool.core.collection.CollUtil;
import cn.hutool.extra.spring.SpringUtil;
import com.aizuda.snailjob.client.job.core.annotation.JobExecutor;
import com.aizuda.snailjob.common.log.SnailJobLog;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.GlobalConstants;
import top.continew.admin.schedule.annotation.ConditionalOnEnabledScheduleJob;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeStatusEnum;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.core.constant.PropertiesConstants;
import top.continew.starter.core.util.CollUtils;
import top.continew.starter.extension.tenant.annotation.TenantIgnore;
import top.continew.starter.extension.tenant.util.TenantUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 公告发布任务
 *
 * @author Charles7c
 * @since 3.7.0
 */
@Slf4j
public class NoticePublishJob {

    private NoticePublishJob() {
    }

    /**
     * 定时发布公告（未启用 Snail Job 则使用它）
     */
    @Component
    @ConditionalOnProperty(prefix = "snail-job", name = PropertiesConstants.ENABLED,
        havingValue = "false")
    public static class Scheduler {

        /**
         * 定时发布公告
         */
        @TenantIgnore
        @Scheduled(cron = "0 * * * * ?")
        @Transactional(rollbackFor = Exception.class)
        public void publishNoticeWithSchedule() {
            log.info("定时任务 [公告发布] 开始执行。");
            publishNotice();
            log.info("定时任务 [公告发布] 执行结束。");
        }
    }

    /**
     * 定时发布公告（启用 Snail Job 时）
     */
    @Component
    @ConditionalOnEnabledScheduleJob
    public static class ScheduleJob {

        /**
         * 通过 Snail Job 定时发布公告
         */
        @TenantIgnore
        @JobExecutor(name = "NoticePublishJob")
        @Transactional(rollbackFor = Exception.class)
        public void publishNoticeWithScheduleJob() {
            SnailJobLog.REMOTE.info("定时任务 [公告发布] 开始执行。");
            publishNotice();
            SnailJobLog.REMOTE.info("定时任务 [公告发布] 执行结束。");
        }
    }

    /**
     * 发布公告
     */
    private static void publishNotice() {
        NoticeMapper noticeMapper = SpringUtil.getBean(NoticeMapper.class);
        // 查询待发布公告
        List<NoticeDO> pendingNotices = noticeMapper.lambdaQuery()
            .eq(NoticeDO::getStatus, NoticeStatusEnum.PENDING)
            .le(NoticeDO::getPublishTime, LocalDateTime.now(GlobalConstants.DEFAULT_ZONE_ID))
            .list();
        if (CollUtil.isEmpty(pendingNotices)) {
            return;
        }
        // 筛选需要发送消息的公告并发送
        List<NoticeDO> noticesWithSystemMessage = pendingNotices.stream()
            .filter(notice -> CollUtil.isNotEmpty(notice.getNoticeMethods()))
            .filter(notice -> notice.getNoticeMethods()
                .contains(NoticeMethodEnum.SYSTEM_MESSAGE.getValue()))
            .toList();
        if (CollUtil.isNotEmpty(noticesWithSystemMessage)) {
            // 发送消息
            // 注意：此处必须顺序执行。本方法运行在 @Transactional + @TenantIgnore 之下，
            // 而事务连接与租户上下文都绑定在 ThreadLocal 上，ForkJoinPool 线程不会继承，
            // 一旦并发执行，消息会脱离事务自动提交，回滚后公告仍为待发布状态并被下一次调度重复推送
            NoticeService noticeService = SpringUtil.getBean(NoticeService.class);
            noticesWithSystemMessage.forEach(notice -> TenantUtils.execute(noticeMapper
                .selectTenantIdById(notice.getId()), () -> noticeService.publish(notice)));
        }
        // 更新状态
        noticeMapper.lambdaUpdate()
            .set(NoticeDO::getStatus, NoticeStatusEnum.PUBLISHED)
            .in(NoticeDO::getId, CollUtils.mapToList(pendingNotices, NoticeDO::getId))
            .update();
    }
}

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

import com.aizuda.snailjob.client.job.core.annotation.JobExecutor;
import com.aizuda.snailjob.common.log.SnailJobLog;
import com.baomidou.mybatisplus.core.plugins.IgnoreStrategy;
import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.common.constant.CacheConstants;
import top.continew.admin.common.util.TransactionUtils;
import top.continew.admin.open.mapper.AppMapper;
import top.continew.admin.open.model.entity.AppDO;
import top.continew.admin.system.mapper.ClientMapper;
import top.continew.admin.system.mapper.DeptMapper;
import top.continew.admin.system.mapper.DictItemMapper;
import top.continew.admin.system.mapper.DictMapper;
import top.continew.admin.system.mapper.MenuMapper;
import top.continew.admin.system.mapper.MessageLogMapper;
import top.continew.admin.system.mapper.MessageMapper;
import top.continew.admin.system.mapper.NoticeLogMapper;
import top.continew.admin.system.mapper.NoticeMapper;
import top.continew.admin.system.mapper.RoleDeptMapper;
import top.continew.admin.system.mapper.RoleMapper;
import top.continew.admin.system.mapper.RoleMenuMapper;
import top.continew.admin.system.mapper.StorageMapper;
import top.continew.admin.system.mapper.UserRoleMapper;
import top.continew.admin.system.mapper.user.UserMapper;
import top.continew.admin.system.mapper.user.UserSocialMapper;
import top.continew.admin.system.model.entity.ClientDO;
import top.continew.admin.system.model.entity.DeptDO;
import top.continew.admin.system.model.entity.DictDO;
import top.continew.admin.system.model.entity.DictItemDO;
import top.continew.admin.system.model.entity.MenuDO;
import top.continew.admin.system.model.entity.MessageDO;
import top.continew.admin.system.model.entity.MessageLogDO;
import top.continew.admin.system.model.entity.NoticeDO;
import top.continew.admin.system.model.entity.NoticeLogDO;
import top.continew.admin.system.model.entity.RoleDO;
import top.continew.admin.system.model.entity.RoleDeptDO;
import top.continew.admin.system.model.entity.RoleMenuDO;
import top.continew.admin.system.model.entity.StorageDO;
import top.continew.admin.system.model.entity.UserRoleDO;
import top.continew.admin.system.model.entity.user.UserDO;
import top.continew.admin.system.service.DictItemCache;
import top.continew.admin.tenant.mapper.PackageMapper;
import top.continew.admin.tenant.mapper.PackageMenuMapper;
import top.continew.admin.tenant.mapper.TenantMapper;
import top.continew.starter.cache.multicache.util.CacheUtils;
import top.continew.starter.extension.tenant.annotation.TenantIgnore;

import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * 演示环境任务（任务示例）
 *
 * @author Charles7c
 * @since 3.2.0
 */
@Component
@RequiredArgsConstructor
public class DemoEnvironmentJob {

    private final DictItemMapper dictItemMapper;
    private final DictMapper dictMapper;
    private final StorageMapper storageMapper;
    private final NoticeMapper noticeMapper;
    private final NoticeLogMapper noticeLogMapper;
    private final MessageMapper messageMapper;
    private final MessageLogMapper messageLogMapper;
    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final UserSocialMapper userSocialMapper;
    private final RoleMapper roleMapper;
    private final RoleDeptMapper roleDeptMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final MenuMapper menuMapper;
    private final DeptMapper deptMapper;
    private final AppMapper appMapper;
    private final ClientMapper clientsMapper;
    private final TenantMapper tenantMapper;
    private final PackageMapper packageMapper;
    private final PackageMenuMapper packageMenuMapper;
    private final DictItemCache dictCache;

    private static final Long DELETE_FLAG = 10000L;
    private static final Long MESSAGE_FLAG = 0L;
    private static final List<Long> USER_FLAG = List
        .of(1L, 547889293968801822L, 547889293968801823L, 547889293968801824L, 547889293968801825L,
            547889293968801826L, 547889293968801827L, 547889293968801828L, 547889293968801829L,
            547889293968801830L, 547889293968801831L, 547889293968801832L, 547889293968801833L,
            547889293968801834L);
    private static final List<Long> ROLE_FLAG =
        List.of(1L, 2L, 3L, 547888897925840927L, 547888897925840928L);
    private static final Long DEPT_FLAG = 547887852587843611L;
    private static final Long USER_ROLE_FLAG = 14L;

    /**
     * 重置演示环境数据
     */
    @TenantIgnore
    @JobExecutor(name = "ResetEnvironmentData")
    @Transactional(rollbackFor = Exception.class)
    public void resetEnvironmentData() {
        try {
            SnailJobLog.REMOTE.info("定时任务 [重置演示环境数据] 开始执行。");
            // 检测待清理数据
            SnailJobLog.REMOTE.info("开始检测演示环境待清理数据项，请稍候...");
            Long dictItemCount =
                dictItemMapper.lambdaQuery().gt(DictItemDO::getId, DELETE_FLAG).count();
            this.log(dictItemCount, "字典项");
            Long dictCount = dictMapper.lambdaQuery().gt(DictDO::getId, DELETE_FLAG).count();
            this.log(dictCount, "字典");
            Long storageCount =
                storageMapper.lambdaQuery().gt(StorageDO::getId, DELETE_FLAG).count();
            this.log(storageCount, "存储");
            Long noticeCount = noticeMapper.lambdaQuery().gt(NoticeDO::getId, DELETE_FLAG).count();
            this.log(noticeCount, "公告");
            Long messageCount = messageMapper.lambdaQuery().count();
            this.log(messageCount, "通知");
            Long userCount = userMapper.lambdaQuery().notIn(UserDO::getId, USER_FLAG).count();
            this.log(userCount, "用户");
            Long roleCount = roleMapper.lambdaQuery().notIn(RoleDO::getId, ROLE_FLAG).count();
            this.log(roleCount, "角色");
            Long menuCount = menuMapper.lambdaQuery().gt(MenuDO::getId, DELETE_FLAG).count();
            this.log(menuCount, "菜单");
            Long deptCount = deptMapper.lambdaQuery().gt(DeptDO::getId, DEPT_FLAG).count();
            this.log(deptCount, "部门");
            Long appCount = appMapper.lambdaQuery().gt(AppDO::getId, DELETE_FLAG).count();
            this.log(appCount, "应用");
            Long clientCount = clientsMapper.lambdaQuery().gt(ClientDO::getId, DELETE_FLAG).count();
            this.log(clientCount, "客户端");
            Long tenantCount = tenantMapper.lambdaQuery().count();
            this.log(tenantCount, "租户");
            Long packageCount = packageMapper.lambdaQuery().count();
            this.log(packageCount, "套餐");
            InterceptorIgnoreHelper.handle(IgnoreStrategy.builder().blockAttack(true).build());
            SnailJobLog.REMOTE.info("演示环境待清理数据项检测完成，开始执行清理。");
            // 清理关联数据
            noticeLogMapper.lambdaUpdate().gt(NoticeLogDO::getNoticeId, DELETE_FLAG).remove();
            messageLogMapper.lambdaUpdate().gt(MessageLogDO::getMessageId, MESSAGE_FLAG).remove();
            roleDeptMapper.lambdaUpdate().notIn(RoleDeptDO::getRoleId, ROLE_FLAG).remove();
            roleMenuMapper.lambdaUpdate().notIn(RoleMenuDO::getRoleId, ROLE_FLAG).remove();
            userRoleMapper.lambdaUpdate().gt(UserRoleDO::getId, USER_ROLE_FLAG).remove();
            userSocialMapper.lambdaUpdate().remove();
            packageMenuMapper.lambdaUpdate().remove();
            SnailJobLog.REMOTE.info("关联表数据项清理完成。");
            // 清理具体数据
            this.clean(dictItemCount, "字典项", dictCache::clear, () -> dictItemMapper.lambdaUpdate()
                .gt(DictItemDO::getId, DELETE_FLAG)
                .remove());
            this.clean(dictCount, "字典", dictCache::clear,
                () -> dictMapper.lambdaUpdate()
                    .gt(DictDO::getId, DELETE_FLAG)
                    .remove());
            this.clean(storageCount, "存储", null, () -> storageMapper.lambdaUpdate()
                .gt(StorageDO::getId, DELETE_FLAG)
                .remove());
            this.clean(noticeCount, "公告", null, () -> noticeMapper.lambdaUpdate()
                .gt(NoticeDO::getId, DELETE_FLAG)
                .remove());
            this.clean(messageCount, "通知", null, () -> messageMapper.lambdaUpdate()
                .gt(MessageDO::getId, MESSAGE_FLAG)
                .remove());
            this.clean(userCount, "用户", null,
                () -> userMapper.lambdaUpdate().notIn(UserDO::getId, USER_FLAG).remove());
            this.clean(roleCount, "角色", null,
                () -> roleMapper.lambdaUpdate().notIn(RoleDO::getId, ROLE_FLAG).remove());
            this.clean(menuCount, "菜单",
                () -> TransactionUtils
                    .afterCommit(() -> CacheUtils.evictAll(CacheConstants.ROLE_MENU_KEY_PREFIX)),
                () -> menuMapper.lambdaUpdate()
                    .gt(MenuDO::getId, DELETE_FLAG)
                    .remove());
            this.clean(deptCount, "部门", null,
                () -> deptMapper.lambdaUpdate().gt(DeptDO::getId, DEPT_FLAG).remove());
            this.clean(appCount, "应用", null,
                () -> appMapper.lambdaUpdate().gt(AppDO::getId, DEPT_FLAG).remove());
            this.clean(clientCount, "客户端", null, () -> clientsMapper.lambdaUpdate()
                .gt(ClientDO::getId, DEPT_FLAG)
                .remove());
            this.clean(tenantCount, "租户", null, () -> tenantMapper.lambdaUpdate().remove());
            this.clean(packageCount, "套餐", null, () -> packageMapper.lambdaUpdate().remove());
            SnailJobLog.REMOTE.info("演示环境数据已清理完成。");
            SnailJobLog.REMOTE.info("定时任务 [重置演示环境数据] 执行结束。");
        } finally {
            InterceptorIgnoreHelper.clearIgnoreStrategy();
        }
    }

    /**
     * 输出日志
     *
     * @param count    待清理数据项数量
     * @param resource 资源名称
     */
    private void log(Long count, String resource) {
        if (count > 0) {
            SnailJobLog.REMOTE.info("检测到 [{}] 待清理数据项：{}条", resource, count);
        }
    }

    /**
     * 清理数据
     *
     * @param count    待清理数据项数量
     * @param resource 资源名称
     * @param invalidate 缓存失效动作
     * @param supplier 清理数据项函数
     */
    private void clean(Long count, String resource, Runnable invalidate, BooleanSupplier supplier) {
        if (count > 0 && supplier.getAsBoolean()) {
            SnailJobLog.REMOTE.info("[{}] 数据项清理完成。", resource);
            if (invalidate != null) {
                invalidate.run();
                SnailJobLog.REMOTE.info("[{}] 数据项缓存将在提交后清理。", resource);
            }
        }
    }
}

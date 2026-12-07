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
import cn.hutool.core.codec.Base64;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.crypto.SecureUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.continew.admin.auth.adapter.ClientPolicyLockTargetResolver;
import top.continew.admin.auth.model.query.OnlineUserQuery;
import top.continew.admin.auth.service.OnlineUserService;
import top.continew.admin.auth.support.AccountProviderRegistry;
import top.continew.admin.auth.support.IpRange;
import top.continew.admin.common.api.auth.AccountTypes;
import top.continew.admin.common.base.service.BaseServiceImpl;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.mapper.ClientMapper;
import top.continew.admin.system.model.entity.ClientDO;
import top.continew.admin.system.model.query.ClientQuery;
import top.continew.admin.system.model.req.ClientReq;
import top.continew.admin.system.model.resp.ClientResp;
import top.continew.admin.system.service.ClientService;
import top.continew.starter.auth.refresh.token.api.AuthPolicyWriteLocked;
import top.continew.starter.auth.refresh.token.service.SessionInvalidationService;
import top.continew.starter.core.constant.StringConstants;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 客户端业务实现
 *
 * @author KAI
 * @author Charles7c
 * @since 3.5.0
 */
@Service
@RequiredArgsConstructor
public class ClientServiceImpl
    extends BaseServiceImpl<ClientMapper, ClientDO, ClientResp, ClientResp, ClientQuery, ClientReq>
    implements ClientService {

    private static final Pattern PATH_WHITESPACE = Pattern.compile("\\s");

    private final OnlineUserService onlineUserService;
    private final SessionInvalidationService sessionInvalidationService;
    private final AccountProviderRegistry accountProviderRegistry;

    @Override
    public void beforeCreate(ClientReq req) {
        req.setClientId(SecureUtil.md5(Base64.encode(IdUtil.fastSimpleUUID())
            .replace(StringConstants.SLASH, StringConstants.EMPTY)
            .replace(StringConstants.PLUS, StringConstants.EMPTY)));
        req.setAccountType(AccountTypes.normalize(req.getAccountType()));
        this.checkAccountType(req.getAccountType());
        this.checkIdleTimeout(req);
        this.normalizeBoundary(req);
        req.setClientKey(StrUtil.emptyToNull(req.getClientKey()));
        this.checkClientKeyRepeat(req.getClientKey(), null);
    }

    @Override
    protected void beforeUpdate(ClientReq req, Long id) {
        // 修改时缺省表示保持原账号类型
        req.setAccountType(StrUtil.emptyToNull(StrUtil.trim(req.getAccountType())));
        if (req.getAccountType() != null) {
            this.checkAccountType(req.getAccountType());
        }
        this.checkIdleTimeout(req);
        this.normalizeBoundary(req);
        this.checkClientKeyRepeat(req.getClientKey(), id);
    }

    private void checkAccountType(String accountType) {
        AdminMessages.check(!accountProviderRegistry.contains(accountType),
            "auth.client.accountTypeInvalid", accountType);
    }

    /**
     * 规范化并校验访问边界字段
     *
     * <p>与其他字段一致，修改时未提交（null）的字段保持原值：列表提交空列表表示清除规则，客户端标识
     * 提交空串表示清除。列表去除首尾空白并去重。</p>
     *
     * @param req 客户端请求参数
     */
    private void normalizeBoundary(ClientReq req) {
        req.setClientKey(StrUtil.trim(req.getClientKey()));
        req.setAccessPath(this.normalizeList(req.getAccessPath(), this::checkPath));
        req.setDenyPath(this.normalizeList(req.getDenyPath(), this::checkPath));
        req.setIpWhitelist(this.normalizeList(req.getIpWhitelist(), ip -> AdminMessages
            .check(IpRange.parse(ip) == null, "auth.client.ipInvalid", ip)));
    }

    private List<String> normalizeList(List<String> values, Consumer<String> validator) {
        if (values == null) {
            return null;
        }
        List<String> normalized = values.stream()
            .map(value -> value == null ? StringConstants.EMPTY : value.trim())
            .distinct()
            .collect(Collectors.toCollection(ArrayList::new));
        normalized.forEach(validator);
        return normalized;
    }

    private void checkPath(String path) {
        AdminMessages.check(!path.startsWith(StringConstants.SLASH) || PATH_WHITESPACE.matcher(path)
            .find(), "auth.client.pathInvalid", path);
    }

    private void checkClientKeyRepeat(String clientKey, Long id) {
        if (StrUtil.isEmpty(clientKey)) {
            return;
        }
        AdminMessages.check(baseMapper.lambdaQuery()
            .eq(ClientDO::getClientKey, clientKey)
            .ne(id != null, ClientDO::getId, id)
            .exists(), "auth.client.keyDuplicate", clientKey);
    }

    /**
     * 校验闲置失效阈值
     *
     * <p>1~59 秒虽然语法上合法，但保存配置会立刻撤销该客户端的全部会话，用户重新登录后不到一分钟
     * 又会再次闲置失效，等同于把客户端锁死。这类值基本是「想填小时却填了秒」的手误，直接挡在入口。</p>
     *
     * @param req 客户端请求参数
     */
    private void checkIdleTimeout(ClientReq req) {
        Long idleTimeout = req.getRefreshTokenIdleTimeout();
        AdminMessages.check(idleTimeout != null && idleTimeout > 0 && idleTimeout < 60,
            "auth.client.idleRange");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(ClientPolicyLockTargetResolver.class)
    public void update(ClientReq req, Long id) {
        super.update(req, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @AuthPolicyWriteLocked(ClientPolicyLockTargetResolver.class)
    public void delete(List<Long> ids) {
        super.delete(ids);
    }

    @Override
    public void beforeDelete(List<Long> ids) {
        // 如果还存在在线用户，则不能删除
        OnlineUserQuery query = new OnlineUserQuery();
        List<String> clientIds = new ArrayList<>(ids.size());
        for (Long id : ids) {
            ClientDO client = this.getById(id);
            query.setClientId(client.getClientId());
            AdminMessages.check(ObjectUtil.isNotEmpty(onlineUserService.list(query)),
                "auth.client.inUse", client.getClientId());
            clientIds.add(client.getClientId());
        }
        // 所有客户端都通过在线校验后，再统一撤销长期会话，避免部分撤销后删除失败。
        for (String clientId : clientIds) {
            sessionInvalidationService.invalidateClient(clientId);
        }
    }

    @Override
    public void afterUpdate(ClientReq req, ClientDO entity) {
        if (StringConstants.EMPTY.equals(req.getClientKey())) {
            // updateById 按 NOT_EMPTY 跳过空串，清除标识在这里写入 NULL
            baseMapper.lambdaUpdate()
                .set(ClientDO::getClientKey, null)
                .eq(ClientDO::getId, entity.getId())
                .update();
        }
        // 客户端配置全部属于认证策略。传输模式、有效期、并发规则或状态发生修改后，
        // 旧 Session 不能继续按历史策略运行，统一要求重新登录。
        sessionInvalidationService.invalidateClient(entity.getClientId());
    }

    @Override
    public ClientResp getByClientId(String clientId) {
        return baseMapper.lambdaQuery()
            .eq(ClientDO::getClientId, clientId)
            .oneOpt()
            .map(client -> BeanUtil.copyProperties(client, ClientResp.class))
            .orElse(null);
    }
}

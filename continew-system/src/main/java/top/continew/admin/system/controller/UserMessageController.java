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

import cn.hutool.core.collection.CollUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.continew.admin.common.context.UserContextHolder;
import top.continew.admin.common.i18n.AdminMessages;
import top.continew.admin.system.enums.NoticeMethodEnum;
import top.continew.admin.system.enums.NoticeScopeEnum;
import top.continew.admin.system.model.query.MessageQuery;
import top.continew.admin.system.model.query.NoticeQuery;
import top.continew.admin.system.model.resp.message.MessageDetailResp;
import top.continew.admin.system.model.resp.message.MessageResp;
import top.continew.admin.system.model.resp.message.MessageUnreadResp;
import top.continew.admin.system.model.resp.notice.NoticeDetailResp;
import top.continew.admin.system.model.resp.notice.NoticeResp;
import top.continew.admin.system.model.resp.notice.NoticeUnreadCountResp;
import top.continew.admin.system.service.MessageService;
import top.continew.admin.system.service.NoticeService;
import top.continew.starter.extension.crud.model.query.PageQuery;
import top.continew.starter.extension.crud.model.req.IdsReq;
import top.continew.starter.extension.crud.model.resp.BasePageResp;
import top.continew.starter.extension.crud.model.resp.PageResp;
import top.continew.starter.log.annotation.Log;

import jakarta.validation.Valid;
import java.util.List;

/**
 * 个人消息 API
 *
 * @author Charles7c
 * @since 3.6.0
 */
@Tag(name = "个人消息 API")
@RestController
@RequiredArgsConstructor
@RequestMapping("/user/message")
public class UserMessageController {

    private final NoticeService noticeService;
    private final MessageService messageService;

    /**
     * 统计当前用户未读消息数量。
     *
     * @param detail 是否查询未读明细
     * @return 未读消息统计
     */
    @Log(ignore = true)
    @Operation(summary = "查询未读消息数量", description = "查询当前用户的未读消息数量")
    @Parameter(name = "detail", description = "是否查询详情", example = "true", in = ParameterIn.QUERY)
    @GetMapping("/unread")
    public MessageUnreadResp countUnreadMessage(@RequestParam(required = false) Boolean detail) {
        return messageService.countUnreadByUserId(UserContextHolder.getUserId(), detail);
    }

    /**
     * 分页查询当前用户的消息列表。
     *
     * @param query 消息查询条件
     * @param pageQuery 分页查询参数
     * @return 消息分页结果
     */
    @Operation(summary = "分页查询消息列表", description = "分页查询消息列表")
    @GetMapping
    public PageResp<MessageResp> page(@Valid MessageQuery query, @Valid PageQuery pageQuery) {
        query.setUserId(UserContextHolder.getUserId());
        return messageService.page(query, pageQuery);
    }

    @Operation(summary = "查询消息", description = "查询消息详情")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @GetMapping("/{id}")
    public MessageDetailResp getMessage(@PathVariable Long id) {
        Long userId = UserContextHolder.getUserId();
        MessageDetailResp detail = messageService.get(id, userId);
        AdminMessages.check(detail == null, "system.message.unavailable");
        AdminMessages.check(NoticeScopeEnum.USER.equals(detail.getScope()) && !CollUtil
            .contains(detail.getUsers(), userId.toString()), "system.message.unavailable");
        messageService.readMessage(List.of(id), userId);
        detail.setIsRead(true);
        return detail;
    }

    /**
     * 删除当前用户指定的消息。
     *
     * @param req 消息 ID 请求
     */
    @Operation(summary = "删除消息", description = "删除消息")
    @DeleteMapping
    public void delete(@RequestBody @Valid IdsReq req) {
        messageService.delete(req.getIds(), UserContextHolder.getUserId());
    }

    /**
     * 将指定消息标记为已读。
     *
     * @param req 消息 ID 请求
     */
    @Operation(summary = "消息标记为已读", description = "将消息标记为已读状态")
    @PatchMapping("/read")
    public void read(@RequestBody @Valid IdsReq req) {
        messageService.readMessage(req.getIds(), UserContextHolder.getUserId());
    }

    /**
     * 将当前用户全部消息标记为已读。
     */
    @Operation(summary = "消息全部已读", description = "将所有消息标记为已读状态")
    @PatchMapping("/readAll")
    public void readAll() {
        messageService.readMessage(null, UserContextHolder.getUserId());
    }

    /**
     * 统计当前用户未读公告数量。
     *
     * @return 未读公告数量响应
     */
    @Log(ignore = true)
    @Operation(summary = "查询未读公告数量", description = "查询当前用户的未读公告数量")
    @GetMapping("/notice/unread")
    public NoticeUnreadCountResp countUnreadNotice() {
        Long userId = UserContextHolder.getUserId();
        return new NoticeUnreadCountResp(noticeService.listUnreadIdsByUserId(null, userId).size());
    }

    /**
     * 按通知方式查询当前用户未读公告 ID。
     *
     * @param method 通知方式
     * @return 未读公告 ID 列表
     */
    @Log(ignore = true)
    @Operation(summary = "查询未读公告", description = "查询当前用户的未读公告")
    @Parameter(name = "method", description = "通知方式", example = "LOGIN_POPUP",
        in = ParameterIn.PATH)
    @GetMapping("/notice/unread/{method}")
    public List<Long> listUnreadNotice(@PathVariable String method) {
        return noticeService.listUnreadIdsByUserId(NoticeMethodEnum.valueOf(method),
            UserContextHolder.getUserId());
    }

    /**
     * 分页查询当前用户可见的公告列表。
     *
     * @param query 公告查询条件
     * @param pageQuery 分页查询参数
     * @return 公告分页结果
     */
    @Operation(summary = "分页查询公告列表", description = "分页查询公告列表")
    @GetMapping("/notice")
    public BasePageResp<NoticeResp> pageNotice(@Valid NoticeQuery query,
        @Valid PageQuery pageQuery) {
        query.setUserId(UserContextHolder.getUserId());
        return noticeService.page(query, pageQuery);
    }

    @Operation(summary = "查询公告", description = "查询公告详情")
    @Parameter(name = "id", description = "ID", example = "1", in = ParameterIn.PATH)
    @GetMapping("/notice/{id}")
    public NoticeDetailResp getNotice(@PathVariable Long id) {
        Long userId = UserContextHolder.getUserId();
        NoticeDetailResp detail = noticeService.getForUser(id, userId);
        AdminMessages.check(detail == null, "system.notice.unavailable");
        noticeService.readNotice(id, userId);
        return detail;
    }
}

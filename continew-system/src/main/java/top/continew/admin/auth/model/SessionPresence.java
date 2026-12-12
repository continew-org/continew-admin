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

package top.continew.admin.auth.model;

/**
 * 会话在线与闲置派生结果
 *
 * <p>最后活跃时间为 epoch 毫秒；没有活跃记录时按会话最近刷新时间推算，
 * 此时 {@code activeTimeExact} 为 false 且 {@code idleExpireAt} 恒为 null。</p>
 *
 * @param sessionId        登录会话 ID
 * @param lastActiveTime   最后活跃时间（epoch 毫秒，无记录时为推算值）
 * @param activeTimeExact  最后活跃时间是否精确（false 表示按最近刷新时间推算）
 * @param idleExpireAt     预计因闲置失效的时间（epoch 毫秒），无活跃记录或未配置闲置失效时为 null
 * @param idleExpired      是否已闲置超时
 * @param online           是否在线
 * @author KAI
 * @since 5.0.0
 */
public record SessionPresence(String sessionId, long lastActiveTime, boolean activeTimeExact,
    Long idleExpireAt, boolean idleExpired, boolean online) {
}

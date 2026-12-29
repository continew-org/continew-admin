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

package top.continew.admin.common.util;

import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * 事务工具类
 *
 * @author Charles7c
 * @since 5.0.0
 */
@Slf4j
public class TransactionUtils {

    /**
     * 工具类禁止实例化。
     */
    private TransactionUtils() {
    }

    /**
     * 将动作注册为事务提交后的回调
     *
     * <p>注册事务提交后执行的动作；无活动事务时立即执行。</p>
     *
     * @param action 事务提交后执行的动作
     */
    public static void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {

            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /**
     * 将多个动作注册为事务提交后的回调，同一事务内复用同一收集器并聚合各动作失败
     *
     * <p>无活动事务时立即执行全部动作，任一动作失败不阻断其余动作，最后保留首个异常。</p>
     *
     * @param actions 事务提交后执行的动作集合
     * @since 5.0.0
     */
    public static void afterCommitEach(Collection<Runnable> actions) {
        if (actions == null || actions.isEmpty()) {
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            RuntimeException failure = runAll(actions);
            if (failure != null) {
                throw failure;
            }
            return;
        }
        for (TransactionSynchronization synchronization : TransactionSynchronizationManager
            .getSynchronizations()) {
            if (synchronization instanceof AfterCommitCollector collector && collector
                .isAccepting()) {
                collector.addAll(actions);
                return;
            }
        }
        AfterCommitCollector collector = new AfterCommitCollector();
        TransactionSynchronizationManager.registerSynchronization(collector);
        collector.addAll(actions);
    }

    /**
     * 顺序执行全部动作并聚合异常，单个动作失败不阻断后续动作
     *
     * @param actions 待执行动作集合
     * @return 首个执行失败的异常，全部成功时为 {@code null}
     */
    private static RuntimeException runAll(Collection<Runnable> actions) {
        RuntimeException aggregateFailure = null;
        for (Runnable action : actions) {
            try {
                action.run();
            } catch (RuntimeException e) {
                log.error("事务提交后动作执行失败", e);
                if (aggregateFailure == null) {
                    aggregateFailure = e;
                } else if (aggregateFailure != e) {
                    aggregateFailure.addSuppressed(e);
                }
            }
        }
        return aggregateFailure;
    }

    private static final class AfterCommitCollector implements TransactionSynchronization {

        private final List<Runnable> actions = new ArrayList<>();
        private boolean completed;

        /**
         * 追加待执行动作
         *
         * @param newActions 新增动作集合
         */
        private void addAll(Collection<Runnable> newActions) {
            actions.addAll(newActions);
        }

        /**
         * 是否仍可接收新动作
         *
         * @return 未完成排空时返回 {@code true}
         */
        private boolean isAccepting() {
            return !completed;
        }

        /**
         * 循环排空动作并聚合批次异常，执行期间新登记的动作也会一并处理
         *
         * @return 首个批次失败异常，全部成功时为 {@code null}
         */
        private RuntimeException drain() {
            RuntimeException aggregateFailure = null;
            while (!actions.isEmpty()) {
                List<Runnable> batch = new ArrayList<>(actions);
                actions.clear();
                RuntimeException batchFailure = runAll(batch);
                if (batchFailure != null) {
                    if (aggregateFailure == null) {
                        aggregateFailure = batchFailure;
                    } else if (aggregateFailure != batchFailure) {
                        aggregateFailure.addSuppressed(batchFailure);
                    }
                }
            }
            return aggregateFailure;
        }

        /**
         * 提交后执行全部收集动作并抛出聚合异常
         */
        @Override
        public void afterCommit() {
            RuntimeException failure = drain();
            if (failure != null) {
                throw failure;
            }
        }

        /**
         * 事务完成后兜底排空动作并释放收集器
         *
         * @param status 事务完成状态
         */
        @Override
        public void afterCompletion(int status) {
            try {
                if (status == TransactionSynchronization.STATUS_COMMITTED) {
                    RuntimeException failure = drain();
                    if (failure != null) {
                        throw failure;
                    }
                }
            } finally {
                actions.clear();
                completed = true;
            }
        }
    }
}

package com.cat.common.mybatis.util;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务回调工具类：确保缓存清理、外部存储删除、消息投递等副作用仅在事务真正提交后执行，
 * 避免事务未提交时并发读把旧数据回填缓存，或事务回滚时误执行外部副作用。
 */
public final class TransactionUtils {

    private TransactionUtils() {
    }

    /**
     * 在当前事务提交后执行回调；若当前无活跃事务同步，则立即执行。
     */
    public static void afterCommit(Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

    /**
     * 在当前事务完成后执行回调（无论提交或回滚）；若当前无活跃事务同步，则立即执行。
     */
    public static void afterCompletion(Runnable action) {
        if (action == null) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }

}

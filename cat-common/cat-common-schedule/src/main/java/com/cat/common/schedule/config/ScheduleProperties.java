package com.cat.common.schedule.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 定时任务调度与 ShedLock 分布式锁配置属性（前缀：{@code cat.schedule}）
 */
@Data
@ConfigurationProperties(prefix = "cat.schedule")
public class ScheduleProperties {

    /**
     * 是否启用定时任务调度与 ShedLock 自动装配（离线单测或运维节点可设为 false 一键关闭）
     */
    private boolean enabled = true;

    /**
     * 定时任务调度线程池核心大小（避免 Spring 默认单线程导致慢任务阻塞其他定时任务）
     */
    private int poolSize = 4;

    /**
     * 定时任务线程名前缀
     */
    private String threadNamePrefix = "cat-schedule-";

    /**
     * 停机时等待正在执行的定时任务完成的最大秒数
     */
    private int awaitTerminationSeconds = 30;

    /**
     * ShedLock 全局默认最大锁持有时间（供 {@code @EnableSchedulerLock} 占位符读取）
     */
    private String defaultLockAtMostFor = "30m";

    /**
     * ShedLock 全局默认最小锁持有时间（供 {@code @EnableSchedulerLock} 占位符读取）
     */
    private String defaultLockAtLeastFor = "0s";

    /**
     * ShedLock Redis Key 前缀（与 ShedLock 默认 {@code job-lock} 兼容）
     */
    private String keyPrefix = "job-lock";

    /**
     * ShedLock 环境/应用隔离段（留空时默认自动拼装 {@code ${spring.application.name}:shedLock}）
     */
    private String lockEnvironment;

    /**
     * 是否在每次定时任务触发时自动生成独立 {@code traceId} 写入 SLF4J MDC（任务结束后自动清理）
     */
    private boolean traceIdEnabled = true;

}

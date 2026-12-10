package com.cat.simple.task.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 定时与启动初始化任务配置属性（前缀：{@code cat.task}）
 */
@Data
@Component
@ConfigurationProperties(prefix = "cat.task")
public class TaskProperties {

    /**
     * 应用启动时是否自动校验并补齐超级管理员与基础角色（测试环境可设为 false 关闭）
     */
    private boolean initSystemEnabled = true;

    /**
     * 审计日志每日归档 Cron 表达式（供 {@code @Scheduled} 占位符读取，默认每晚 23:00）
     */
    private String webLogBakCron = "0 0 23 * * ?";

    /**
     * 审计日志主表保留天数（默认 1 天，归档前一日 00:00 之前的日志至 {@code cat_web_log_bak}）
     */
    private int webLogRetainDays = 1;

}

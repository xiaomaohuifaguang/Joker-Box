package com.cat.simple.task;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.cat.simple.log.mapper.WebLogMapper;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.task.config.TaskProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 审计日志定时归档任务。
 * <p>
 * 每日定时将 {@code cat_web_log} 中早于保留窗口的日志原子归档至 {@code cat_web_log_bak} 并从主表清理，
 * 通过 ShedLock 分布式锁保证多实例部署下仅执行一次。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebLogBakTask {

    private final WebLogMapper webLogMapper;
    private final TaskProperties taskProperties;

    /**
     * 归档并清理过期的 Web 审计日志
     */
    @Scheduled(cron = "${cat.task.web-log-bak-cron:0 0 23 * * ?}")
    @SchedulerLock(name = "WebLogBakTask.bak", lockAtMostFor = "30m")
    @Transactional(rollbackFor = Exception.class)
    public void bak() {
        int retainDays = Math.max(1, taskProperties.getWebLogRetainDays());
        LocalDate cutoffDate = LocalDate.now().minusDays(retainDays);
        LocalDateTime cutoffTime = cutoffDate.atStartOfDay();
        String cutoffDateStr = cutoffDate.format(DateTimeFormatter.ISO_LOCAL_DATE);

        int archived = webLogMapper.archiveBefore(cutoffDateStr);
        int deleted = webLogMapper.delete(new LambdaQueryWrapper<WebLogDO>()
                .lt(WebLogDO::getEndTime, cutoffTime));
        log.info("[WebLogBakTask] 审计日志归档完成 cutoff={}, archived={}, deleted={}",
                cutoffDateStr, archived, deleted);
    }

}

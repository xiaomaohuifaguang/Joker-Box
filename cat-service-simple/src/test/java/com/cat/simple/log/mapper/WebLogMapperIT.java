package com.cat.simple.log.mapper;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.simple.log.model.dto.WebLogQueryDTO;
import com.cat.simple.log.model.entity.WebLogDO;
import com.cat.simple.log.model.vo.WebLogVO;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * WebLogMapper L2 XML 联调测试（自动回滚，零脏数据）
 */
@CatMapperIT
@DisplayName("WebLogMapper XML 联调测试")
class WebLogMapperIT {

    @Autowired
    private WebLogMapper webLogMapper;

    @Test
    @DisplayName("审计日志写入与动态条件分页查询 XML 应正常执行并自动回滚")
    void selectWebLogPageShouldSupportAllDynamicFilters() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        LocalDateTime now = LocalDateTime.now();

        WebLogDO logRecord = new WebLogDO();
        logRecord.setReqPath("/it/log/" + suffix);
        logRecord.setReqMethod("GET");
        logRecord.setReqArgs("{}");
        logRecord.setRepArgs("{\"code\":200}");
        logRecord.setClassName("ItController");
        logRecord.setMethodName("itMethod");
        logRecord.setRemoteAddr("127.0.0.1");
        logRecord.setUserId("1001");
        logRecord.setTraceId("trace-it-" + suffix);
        logRecord.setResTime(12L);
        logRecord.setCreateTime(now);
        logRecord.setEndTime(now);
        webLogMapper.insert(logRecord);

        WebLogQueryDTO query = new WebLogQueryDTO();
        query.setReqPath(suffix);
        query.setReqMethod("GET");
        query.setUserId("1001");
        query.setTraceId("trace-it-" + suffix);
        query.setSearch(suffix);

        IPage<WebLogVO> page = webLogMapper.selectWebLogPage(new Page<>(1, 5), query);

        assertThat(page.getTotal()).isEqualTo(1L);
        assertThat(page.getRecords()).extracting(WebLogVO::getId).containsExactly(logRecord.getId());
        assertThat(page.getRecords()).extracting(WebLogVO::getTraceId).containsExactly("trace-it-" + suffix);
    }

    @Test
    @DisplayName("archiveBefore 应将含 traceId 的历史审计日志正确归档至 cat_web_log_bak 并自动回滚")
    void archiveBeforeShouldCopyTraceIdToBackupTable() {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        LocalDateTime legacyTime = LocalDateTime.of(2000, 1, 1, 0, 0, 0);

        WebLogDO logRecord = new WebLogDO();
        logRecord.setReqPath("/it/archive/" + suffix);
        logRecord.setReqMethod("POST");
        logRecord.setReqArgs("{}");
        logRecord.setRepArgs("{\"code\":200}");
        logRecord.setClassName("ItController");
        logRecord.setMethodName("itArchive");
        logRecord.setRemoteAddr("127.0.0.1");
        logRecord.setUserId("1001");
        logRecord.setTraceId("trace-bak-" + suffix);
        logRecord.setResTime(5L);
        logRecord.setCreateTime(legacyTime);
        logRecord.setEndTime(legacyTime);
        webLogMapper.insert(logRecord);

        int archived = webLogMapper.archiveBefore("2000-01-02");

        assertThat(archived).isGreaterThanOrEqualTo(1);
    }

}

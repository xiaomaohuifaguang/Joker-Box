package com.cat.simple.stat.mapper;

import com.cat.simple.stat.model.entity.StatBucket;
import com.cat.simple.support.CatMapperIT;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统计中心 Mapper XML L2 联调测试（纯只读聚合验证）
 */
@CatMapperIT
@DisplayName("统计中心 Mapper XML 联调测试")
class StatisticalCenterMapperIT {

    @Autowired
    private StatisticalCenterMapper statisticalCenterMapper;

    @Test
    @DisplayName("用户总数、今日新增、按天注册与接口请求 Top N 聚合 SQL 应正常执行")
    void aggregationQueriesShouldExecuteCleanly() {
        long total = statisticalCenterMapper.countActiveUsers();
        long today = statisticalCenterMapper.countActiveUsersSince(LocalDate.now().atStartOfDay());
        List<StatBucket> daily = statisticalCenterMapper.registerCountByDate(LocalDate.now().minusDays(6).atStartOfDay());
        List<StatBucket> topApis = statisticalCenterMapper.apiReqTotal(10);

        assertThat(total).isGreaterThanOrEqualTo(0L);
        assertThat(today).isGreaterThanOrEqualTo(0L);
        assertThat(daily).isNotNull();
        assertThat(topApis).isNotNull().hasSizeLessThanOrEqualTo(10);
    }

}

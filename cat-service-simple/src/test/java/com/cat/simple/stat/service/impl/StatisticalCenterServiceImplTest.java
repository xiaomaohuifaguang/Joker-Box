package com.cat.simple.stat.service.impl;

import com.cat.simple.stat.mapper.StatisticalCenterMapper;
import com.cat.simple.stat.model.entity.StatBucket;
import com.cat.simple.stat.model.vo.ChartDataVO;
import com.cat.simple.stat.model.vo.PeopleCountVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("StatisticalCenterServiceImpl 统计中心单元测试")
class StatisticalCenterServiceImplTest {

    @Mock
    private StatisticalCenterMapper statisticalCenterMapper;

    @InjectMocks
    private StatisticalCenterServiceImpl statisticalCenterService;

    @Test
    @DisplayName("peopleCount 应返回总用户数与今日新增数")
    void peopleCountShouldReturnTotals() {
        when(statisticalCenterMapper.countActiveUsers()).thenReturn(128L);
        when(statisticalCenterMapper.countActiveUsersSince(LocalDate.now().atStartOfDay())).thenReturn(5L);

        PeopleCountVO vo = statisticalCenterService.peopleCount();
        assertThat(vo.getTotal()).isEqualTo(128L);
        assertThat(vo.getTodayRegister()).isEqualTo(5L);
    }

    @Test
    @DisplayName("peopleCreateByDay 应按自然日连续生成 X 轴并在无注册日自动补 0，且对入参范围做兜底")
    void peopleCreateByDayShouldFillMissingDaysWithZero() {
        LocalDate today = LocalDate.now();
        String todayStr = today.format(DateTimeFormatter.ISO_LOCAL_DATE);
        String twoDaysAgoStr = today.minusDays(2).format(DateTimeFormatter.ISO_LOCAL_DATE);

        when(statisticalCenterMapper.registerCountByDate(today.minusDays(6).atStartOfDay()))
                .thenReturn(List.of(
                        new StatBucket(twoDaysAgoStr, 4L),
                        new StatBucket(todayStr, 9L)
                ));

        ChartDataVO chart = statisticalCenterService.peopleCreateByDay(0); // <=0 回退默认 7 天
        assertThat(chart.getXdata()).hasSize(7);
        assertThat(chart.getXdata().getLast()).isEqualTo(todayStr);
        assertThat(chart.getYdata()).containsExactly(0L, 0L, 0L, 0L, 4L, 0L, 9L);

        // 超出上限按 90 天裁剪
        when(statisticalCenterMapper.registerCountByDate(any())).thenReturn(List.of());
        ChartDataVO capped = statisticalCenterService.peopleCreateByDay(200);
        assertThat(capped.getXdata()).hasSize(90);
        assertThat(capped.getYdata()).hasSize(90);
    }

    @Test
    @DisplayName("apiReqTotal 应映射 Top N 接口名称与调用次数，空结果返回空数组")
    void apiReqTotalShouldMapTopEndpointsAndHandleEmpty() {
        when(statisticalCenterMapper.apiReqTotal(10)).thenReturn(List.of(
                new StatBucket("认证-登录", 200L),
                new StatBucket("用户-分页", 88L)
        ));
        ChartDataVO chart = statisticalCenterService.apiReqTotal(0); // <=0 回退默认 10
        assertThat(chart.getXdata()).containsExactly("认证-登录", "用户-分页");
        assertThat(chart.getYdata()).containsExactly(200L, 88L);

        when(statisticalCenterMapper.apiReqTotal(50)).thenReturn(List.of());
        ChartDataVO empty = statisticalCenterService.apiReqTotal(999); // 超出 50 裁剪
        verify(statisticalCenterMapper).apiReqTotal(50);
        assertThat(empty.getXdata()).isEmpty();
        assertThat(empty.getYdata()).isEmpty();
    }

}

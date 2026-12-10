package com.cat.simple.stat.controller;

import com.cat.simple.stat.model.vo.ChartDataVO;
import com.cat.simple.stat.model.vo.PeopleCountVO;
import com.cat.simple.stat.service.StatisticalCenterService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 统计中心控制器 L1 Web 切片测试
 */
@CatWebMvcTest(controllers = StatisticalCenterController.class)
@DisplayName("StatisticalCenterController Web 切片测试")
class StatisticalCenterControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private StatisticalCenterService statisticalCenterService;

    @Test
    @DisplayName("未登录访问统计中心接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/statisticalCenter/peopleCount"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(statisticalCenterService);
    }

    @Test
    @DisplayName("统计接口应正确路由、校验参数范围并将数值指标序列化为 JSON 数字而非字符串")
    void statEndpointsShouldRouteValidateAndSerializeNumbers() throws Exception {
        when(statisticalCenterService.peopleCount()).thenReturn(new PeopleCountVO(100L, 3L));
        when(statisticalCenterService.peopleCreateByDay(7))
                .thenReturn(new ChartDataVO(List.of("2026-12-10", "2026-12-11"), new long[]{2L, 5L}));
        when(statisticalCenterService.apiReqTotal(10))
                .thenReturn(new ChartDataVO(List.of("用户-列表"), new long[]{42L}));

        mockMvc.perform(get("/statisticalCenter/peopleCount").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").isNumber())
                .andExpect(jsonPath("$.data.total").value(100))
                .andExpect(jsonPath("$.data.todayRegister").isNumber())
                .andExpect(jsonPath("$.data.todayRegister").value(3));

        mockMvc.perform(get("/statisticalCenter/peopleCreateByDay").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.xdata[0]").value("2026-12-10"))
                .andExpect(jsonPath("$.data.ydata[1]").isNumber())
                .andExpect(jsonPath("$.data.ydata[1]").value(5));

        mockMvc.perform(get("/statisticalCenter/apiReqTotal").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.xdata[0]").value("用户-列表"))
                .andExpect(jsonPath("$.data.ydata[0]").isNumber())
                .andExpect(jsonPath("$.data.ydata[0]").value(42));

        // 越界参数校验 -> 400
        mockMvc.perform(get("/statisticalCenter/peopleCreateByDay")
                        .param("days", "999")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/statisticalCenter/apiReqTotal")
                        .param("limit", "0")
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest());
    }

}

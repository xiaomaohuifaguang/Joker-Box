package com.cat.simple.log.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.log.model.vo.WebLogVO;
import com.cat.simple.log.service.WebLogService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * WebLogController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = WebLogController.class)
@DisplayName("WebLogController Web 切片测试")
class WebLogControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private WebLogService webLogService;

    @Test
    @DisplayName("未登录访问审计日志接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/webLog/info").param("id", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(webLogService);
    }

    @Test
    @DisplayName("审计日志详情与分页查询应正确路由并格式化时间")
    void infoAndQueryPageShouldRouteAndFormatDateTime() throws Exception {
        WebLogVO vo = new WebLogVO();
        vo.setId(1);
        vo.setReqPath("/user/userInfo");
        vo.setReqMethod("GET");
        vo.setCreateTime(LocalDateTime.of(2025, 6, 1, 14, 0, 0));

        when(webLogService.info(1)).thenReturn(vo);
        when(webLogService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));

        mockMvc.perform(get("/webLog/info").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.reqPath").value("/user/userInfo"))
                .andExpect(jsonPath("$.data.createTime").value("2025-06-01 14:00:00"));

        mockMvc.perform(post("/webLog/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

}

package com.cat.simple.mail.controller;

import com.cat.common.model.page.PageResult;
import com.cat.simple.mail.model.vo.MailInfoVO;
import com.cat.simple.mail.service.MailInfoService;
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
 * MailInfoController L1 Web 切片测试
 */
@CatWebMvcTest(controllers = MailInfoController.class)
@DisplayName("MailInfoController Web 切片测试")
class MailInfoControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MailInfoService mailInfoService;

    @Test
    @DisplayName("未登录访问邮件记录接口应返回 401")
    void shouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/mailInfo/info").param("id", "1"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(mailInfoService);
    }

    @Test
    @DisplayName("邮件记录详情与分页查询应正确路由并格式化 sendTime")
    void infoAndQueryPageShouldRouteAndFormatDateTime() throws Exception {
        MailInfoVO vo = new MailInfoVO();
        vo.setId(1);
        vo.setToMail("alice@example.com");
        vo.setSubject("验证码");
        vo.setSendTime(LocalDateTime.of(2025, 6, 1, 9, 15, 0));

        when(mailInfoService.info(1)).thenReturn(vo);
        when(mailInfoService.queryPage(any())).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));

        mockMvc.perform(get("/mailInfo/info").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.toMail").value("alice@example.com"))
                .andExpect(jsonPath("$.data.sendTime").value("2025-06-01 09:15:00"));

        mockMvc.perform(post("/mailInfo/queryPage").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1));
    }

}

package com.cat.simple.systemprompt.controller;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.support.TestSecuritySupport;
import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptUpdateDTO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;
import com.cat.simple.systemprompt.service.SystemPromptService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@CatWebMvcTest(controllers = SystemPromptController.class)
@DisplayName("SystemPromptController Web 切片测试")
class SystemPromptControllerWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SystemPromptService systemPromptService;

    @Test
    @DisplayName("未登录访问 /systemPrompt/active 应返回 401")
    void activeShouldReturn401WhenUnauthenticated() throws Exception {
        mockMvc.perform(get("/systemPrompt/active"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
        verifyNoInteractions(systemPromptService);
    }

    @Test
    @DisplayName("新增系统提示缺少截止时间应返回 400")
    void addShouldReturn400WhenDeadTimeMissing() throws Exception {
        mockMvc.perform(post("/systemPrompt/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt": "系统升级通知"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(systemPromptService);
    }

    @Test
    @DisplayName("CRUD、分页与生效提示查询路由与时间格式序列化正常")
    void endpointsWorkCorrectly() throws Exception {
        SystemPromptVO vo = new SystemPromptVO()
                .setId(1).setPrompt("维护通知").setCreateBy("1").setCreateByName("超级管理员")
                .setCreateTime(LocalDateTime.of(2025, 6, 1, 9, 0, 0))
                .setDeadTime(LocalDateTime.of(2025, 6, 2, 9, 0, 0));

        when(systemPromptService.add(any(SystemPromptCreateDTO.class))).thenReturn(1);
        when(systemPromptService.info(1)).thenReturn(vo);
        when(systemPromptService.queryPage(any(SystemPromptQueryDTO.class))).thenReturn(PageResult.of(List.of(vo), 1L, 1L, 10L));
        when(systemPromptService.listActive()).thenReturn(List.of(vo));

        mockMvc.perform(post("/systemPrompt/add")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"prompt": "维护通知", "deadTime": "2025-06-02 09:00:00"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").value(1));

        mockMvc.perform(post("/systemPrompt/update")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"id": 1, "prompt": "维护通知更新", "deadTime": "2025-06-03 09:00:00"}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(systemPromptService).update(any(SystemPromptUpdateDTO.class));

        mockMvc.perform(get("/systemPrompt/info").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.createByName").value("超级管理员"))
                .andExpect(jsonPath("$.data.deadTime").value("2025-06-02 09:00:00"));

        mockMvc.perform(post("/systemPrompt/queryPage")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"current": 1, "size": 10, "search": "维护", "activeOnly": true}
                                """)
                        .with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.records[0].prompt").value("维护通知"));

        mockMvc.perform(get("/systemPrompt/active").with(TestSecuritySupport.asDefaultUser()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].prompt").value("维护通知"));

        mockMvc.perform(post("/systemPrompt/remove").param("id", "1").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));
        verify(systemPromptService).remove(1);
    }

    @Test
    @DisplayName("详情不存在时统一返回业务错误")
    void infoNotFoundReturnsBusinessError() throws Exception {
        when(systemPromptService.info(999)).thenThrow(new BaseBusinessException("系统提示不存在: 999"));

        mockMvc.perform(get("/systemPrompt/info").param("id", "999").with(TestSecuritySupport.asAdmin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value((int) HttpResultStatus.ERROR.code()))
                .andExpect(jsonPath("$.msg").value("系统提示不存在: 999"));
    }

}

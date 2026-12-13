package com.cat.simple.process.controller;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.process.service.ProcessInstanceService;
import com.cat.simple.support.CatWebMvcTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@CatWebMvcTest(controllers = {ProcessDefinitionController.class, ProcessInstanceController.class})
@DisplayName("Process Controllers Web 切片测试")
class ProcessControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProcessDefinitionService processDefinitionService;

    @MockitoBean
    private ProcessInstanceService processInstanceService;

    @Test
    @DisplayName("未登录访问 GET /processDefinition/deployList 返回 401")
    void unauthenticatedReturns401() throws Exception {
        mockMvc.perform(get("/processDefinition/deployList"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(401));
    }

    @Test
    @DisplayName("POST /processDefinition/add 缺少必填项触发 400 参数校验")
    void addDefinitionValidationFails() throws Exception {
        mockMvc.perform(post("/processDefinition/add")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(processDefinitionService);
    }

    @Test
    @DisplayName("GET /processDefinition/info 正常路由并返回 VO")
    void getDefinitionInfoOk() throws Exception {
        ProcessDefinitionDetailVO defDetail = new ProcessDefinitionDetailVO();
        defDetail.setId(1);
        defDetail.setProcessName("请假流程");
        defDetail.setVersion("1");
        when(processDefinitionService.info(1, "1")).thenReturn(defDetail);

        mockMvc.perform(get("/processDefinition/info")
                        .with(authentication(authUser()))
                        .param("id", "1")
                        .param("version", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.processName").value("请假流程"));
    }

    @Test
    @DisplayName("任务操作各独立 DTO（claim/pass/reject/back）缺 taskId 统一触发 400 校验")
    void taskActionDtosValidateTaskId() throws Exception {
        for (String path : List.of("/processInstance/claim", "/processInstance/pass",
                "/processInstance/reject", "/processInstance/back")) {
            mockMvc.perform(post(path)
                            .with(authentication(authUser()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"remark\":\"测试\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        verifyNoInteractions(processInstanceService);
    }

    @Test
    @DisplayName("POST /processInstance/start 同步返回新建实例 VO")
    void startProcessReturnsInstance() throws Exception {
        when(processInstanceService.start(any()))
                .thenReturn(new ProcessInstanceVO().setId(99).setCode("JB-20261214-0001"));

        mockMvc.perform(post("/processInstance/start")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processDefinitionId\":1,\"title\":\"出差申请\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.id").value(99))
                .andExpect(jsonPath("$.data.code").value("JB-20261214-0001"));
    }

    private UsernamePasswordAuthenticationToken authUser() {
        LoginUser loginUser = new LoginUser().setUserId(1).setUsername("admin").setAdmin(true);
        return new UsernamePasswordAuthenticationToken(loginUser, null, List.of());
    }

}

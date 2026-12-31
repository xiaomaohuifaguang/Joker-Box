package com.cat.simple.process.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.exception.ProcessValidationException;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.process.service.ProcessInstanceService;
import com.cat.simple.process.service.ProcessTaskService;
import com.cat.simple.support.CatWebMvcTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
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

@CatWebMvcTest(controllers = {
        ProcessDefinitionController.class,
        ProcessInstanceController.class,
        ProcessTaskController.class
})
@Import(ProcessExceptionHandler.class)
@DisplayName("Process Controllers Web 切片测试")
class ProcessControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ProcessDefinitionService processDefinitionService;

    @MockitoBean
    private ProcessInstanceService processInstanceService;

    @MockitoBean
    private ProcessTaskService processTaskService;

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
    @DisplayName("POST /processDefinition/validate 返回 HTTP 200 与结构化 valid/errors/warnings")
    void validateDefinitionReturnsStructuredResult() throws Exception {
        ProcessValidationResultVO result = ProcessValidationResultVO.of(
                List.of(ProcessValidationIssueVO.node("u1", "经理审批", "candidateUsers", "未配置候选审批人")),
                List.of(ProcessValidationIssueVO.node("gw1", "判断", "defaultFlow", "未配置默认分支")));
        when(processDefinitionService.validate(any())).thenReturn(result);

        mockMvc.perform(post("/processDefinition/validate")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processName\":\"请假\",\"processCategory\":\"oa\",\"rawData\":{\"nodes\":[],\"edges\":[]}}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.valid").value(false))
                .andExpect(jsonPath("$.data.errors[0].scope").value("NODE"))
                .andExpect(jsonPath("$.data.errors[0].targetId").value("u1"))
                .andExpect(jsonPath("$.data.errors[0].field").value("candidateUsers"))
                .andExpect(jsonPath("$.data.warnings[0].field").value("defaultFlow"));
    }

    @Test
    @DisplayName("POST /processDefinition/deploy 抛出 ProcessValidationException 返回 HTTP 400 与 data.errors")
    void deployValidationFailureReturns400WithStructuredIssues() throws Exception {
        when(processDefinitionService.deploy(1, null)).thenThrow(new ProcessValidationException(
                List.of(
                        ProcessValidationIssueVO.node("u1", "经理审批", "candidateUsers", "节点 [经理审批] 未配置候选人"),
                        ProcessValidationIssueVO.edge("e1", "分支1", "ruleTree", "连线 [分支1] 未配置条件")
                ),
                List.of(ProcessValidationIssueVO.node("gw1", "分叉", "defaultFlow", "未配置默认分支"))));

        mockMvc.perform(post("/processDefinition/deploy")
                        .with(authentication(authUser()))
                        .param("id", "1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400))
                .andExpect(jsonPath("$.msg").value("节点 [经理审批] 未配置候选人（共 2 处校验未通过）"))
                .andExpect(jsonPath("$.data.errors.length()").value(2))
                .andExpect(jsonPath("$.data.errors[0].targetId").value("u1"))
                .andExpect(jsonPath("$.data.warnings.length()").value(1));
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
    @DisplayName("任务操作各独立 DTO（/processTask/claim|pass|reject|back）缺 taskId 统一触发 400 校验")
    void taskActionDtosValidateTaskId() throws Exception {
        for (String path : List.of("/processTask/claim", "/processTask/pass",
                "/processTask/reject", "/processTask/back")) {
            mockMvc.perform(post(path)
                            .with(authentication(authUser()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"remark\":\"测试\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        verifyNoInteractions(processTaskService);
    }

    @Test
    @DisplayName("前台列表、角标与 deployList 缺少 processCategory 统一返回 400")
    void frontEndpointsRequireProcessCategory() throws Exception {
        for (String path : List.of("/processInstance/application/page", "/processInstance/approval/donePage",
                "/processTask/application/page", "/processTask/approval/page")) {
            mockMvc.perform(post(path)
                            .with(authentication(authUser()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        for (String path : List.of("/processInstance/application/counts", "/processTask/approval/counts",
                "/processDefinition/deployList")) {
            mockMvc.perform(get(path).with(authentication(authUser())))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        verifyNoInteractions(processInstanceService, processTaskService, processDefinitionService);
    }

    @Test
    @DisplayName("拆分后的 4 个分页与 2 个角标接口路由正确并返回标准结构")
    void splitInstanceAndTaskEndpointsRouteCorrectly() throws Exception {
        when(processInstanceService.queryApplicationPage(any())).thenReturn(
                PageResult.of(List.of(new ProcessInstanceVO().setId(10).setProcessCategory("oa")), 1L, 1L, 10L));
        when(processInstanceService.getApplicationCounts("oa")).thenReturn(new ApplicationCountsVO(1, 2, 3));
        when(processInstanceService.queryApprovalDonePage(any())).thenReturn(PageResult.of(List.of(), 0L, 1L, 10L));
        when(processTaskService.queryApplicationTaskPage(any())).thenReturn(
                PageResult.of(List.of(new ProcessTaskVO().setTaskId("t-1").setInstanceId(10)), 1L, 1L, 10L));
        when(processTaskService.queryApprovalTaskPage(any())).thenReturn(PageResult.of(List.of(), 0L, 1L, 10L));
        when(processTaskService.getApprovalCounts("oa")).thenReturn(new ApprovalTaskCountsVO(4, 5));

        mockMvc.perform(post("/processInstance/application/page")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\",\"tab\":\"running\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].id").value(10))
                .andExpect(jsonPath("$.data.records[0].processCategory").value("oa"));

        mockMvc.perform(get("/processInstance/application/counts")
                        .with(authentication(authUser()))
                        .param("processCategory", "oa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingResubmit").value(1))
                .andExpect(jsonPath("$.data.draft").value(2))
                .andExpect(jsonPath("$.data.running").value(3));

        mockMvc.perform(post("/processInstance/approval/donePage")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(post("/processTask/application/page")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].taskId").value("t-1"))
                .andExpect(jsonPath("$.data.records[0].instanceId").value(10));

        mockMvc.perform(post("/processTask/approval/page")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\",\"tab\":\"to_claim\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200));

        mockMvc.perform(get("/processTask/approval/counts")
                        .with(authentication(authUser()))
                        .param("processCategory", "oa"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.todo").value(4))
                .andExpect(jsonPath("$.data.toClaim").value(5));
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

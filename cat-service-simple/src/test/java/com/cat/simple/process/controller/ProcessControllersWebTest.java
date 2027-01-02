package com.cat.simple.process.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.exception.ProcessValidationException;
import com.cat.simple.process.model.vo.ApplicationCountsVO;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.ProcessCcVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.process.service.ProcessInstanceService;
import com.cat.simple.process.service.ProcessTaskService;
import com.cat.simple.support.CatWebMvcTest;
import com.cat.simple.system.model.vo.UserSelectorVO;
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
                List.of(ProcessValidationIssueVO.node("u1", "经理审批", "candidatePool", "未配置候选审批人")),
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
                .andExpect(jsonPath("$.data.errors[0].field").value("candidatePool"))
                .andExpect(jsonPath("$.data.warnings[0].field").value("defaultFlow"));
    }

    @Test
    @DisplayName("POST /processDefinition/deploy 抛出 ProcessValidationException 返回 HTTP 400 与 data.errors")
    void deployValidationFailureReturns400WithStructuredIssues() throws Exception {
        when(processDefinitionService.deploy(1, null)).thenThrow(new ProcessValidationException(
                List.of(
                        ProcessValidationIssueVO.node("u1", "经理审批", "candidatePool", "节点 [经理审批] 未配置候选人"),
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
    @DisplayName("任务操作各独立 DTO（claim|pass|reject|back|transfer|delegate|resolveDelegate）缺必填项统一触发 400")
    void taskActionDtosValidateTaskId() throws Exception {
        for (String path : List.of("/processTask/claim", "/processTask/pass",
                "/processTask/reject", "/processTask/back",
                "/processTask/transfer", "/processTask/delegate", "/processTask/resolveDelegate")) {
            mockMvc.perform(post(path)
                            .with(authentication(authUser()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"remark\":\"测试\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        // transfer / delegate 仅传 taskId 缺 targetUserId 同样返回 400
        for (String path : List.of("/processTask/transfer", "/processTask/delegate")) {
            mockMvc.perform(post(path)
                            .with(authentication(authUser()))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"taskId\":\"t-1\"}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
        mockMvc.perform(get("/processTask/actionCandidates").with(authentication(authUser())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(processTaskService);
    }

    @Test
    @DisplayName("GET /processTask/actionCandidates 与 POST /processTask/transfer|delegate|resolveDelegate 正常路由")
    void transferAndDelegateEndpointsRouteCorrectly() throws Exception {
        when(processTaskService.getActionCandidates("t-1", "transfer"))
                .thenReturn(List.of(new UserSelectorVO().setId(15).setUsername("u15").setNickname("王五")));

        mockMvc.perform(get("/processTask/actionCandidates")
                        .with(authentication(authUser()))
                        .param("taskId", "t-1")
                        .param("action", "transfer"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(15))
                .andExpect(jsonPath("$.data[0].nickname").value("王五"));

        mockMvc.perform(post("/processTask/transfer")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\",\"targetUserId\":15,\"remark\":\"请接手\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/processTask/delegate")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\",\"targetUserId\":15}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/processTask/resolveDelegate")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\",\"remark\":\"已核查\"}"))
                .andExpect(status().isOk());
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
        when(processTaskService.getApprovalCounts("oa")).thenReturn(new ApprovalTaskCountsVO(4, 5, 6, 7));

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
                .andExpect(jsonPath("$.data.toClaim").value(5))
                .andExpect(jsonPath("$.data.delegated").value(6))
                .andExpect(jsonPath("$.data.unreadCc").value(7));
    }

    @Test
    @DisplayName("二阶段 B 抄送接口：startCopyCandidates / copy / ccPage / ccRead / ccReadAll 参数校验与路由")
    void stage2BCcEndpointsValidateAndRouteCorrectly() throws Exception {
        // 参数缺失统一返回 400
        mockMvc.perform(post("/processTask/copy")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/processInstance/approval/ccPage")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/processInstance/approval/ccRead")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        mockMvc.perform(post("/processInstance/approval/ccReadAll")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(processDefinitionService, processInstanceService, processTaskService);

        // 正常路由
        when(processDefinitionService.startCopyCandidates(2, "1"))
                .thenReturn(List.of(new UserSelectorVO().setId(12).setNickname("李四")));
        when(processInstanceService.queryApprovalCcPage(any()))
                .thenReturn(PageResult.of(List.of(new ProcessCcVO().setCcId(101).setInstanceId(58).setReadStatus("0")), 1L, 1L, 10L));

        mockMvc.perform(get("/processDefinition/startCopyCandidates")
                        .with(authentication(authUser()))
                        .param("id", "2")
                        .param("version", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(12));

        mockMvc.perform(post("/processTask/copy")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\",\"targetUserIds\":[12,15],\"remark\":\"请知悉\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/processInstance/approval/ccPage")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\",\"readStatus\":\"0\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.records[0].ccId").value(101));

        mockMvc.perform(post("/processInstance/approval/ccRead")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"instanceId\":58}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/processInstance/approval/ccReadAll")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"processCategory\":\"oa\"}"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("二阶段 C 加签接口：POST /processTask/addSign 参数校验与路由")
    void stage2CAddSignEndpointValidatesAndRoutesCorrectly() throws Exception {
        mockMvc.perform(post("/processTask/addSign")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(processTaskService);

        mockMvc.perform(post("/processTask/addSign")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"taskId\":\"t-1\",\"addSignType\":\"before\",\"targetUserIds\":[12,15],\"remark\":\"请先审核\"}"))
                .andExpect(status().isOk());
        verify(processTaskService).addSign(any());
    }

    @Test
    @DisplayName("POST /processDefinition/previewCandidatePool 参数校验与实时预览返回结构")
    void previewCandidatePoolEndpointValidatesAndReturnsPreview() throws Exception {
        mockMvc.perform(post("/processDefinition/previewCandidatePool")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(400));
        verifyNoInteractions(processDefinitionService);

        when(processDefinitionService.previewCandidatePool(any())).thenReturn(
                new CandidatePoolPreviewVO(
                        1, List.of(2), 1, false,
                        List.of(new UserSelectorVO().setId(101).setUsername("u101").setNickname("张三"))));

        mockMvc.perform(post("/processDefinition/previewCandidatePool")
                        .with(authentication(authUser()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"groups\":[{\"rules\":[{\"type\":\"dept\",\"ids\":[10],\"includeSubDept\":true}]}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.groupCounts[0]").value(2))
                .andExpect(jsonPath("$.data.excludedCount").value(1))
                .andExpect(jsonPath("$.data.truncated").value(false))
                .andExpect(jsonPath("$.data.users[0].id").value(101));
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

package com.cat.simple.process.engine;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackResult;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.guard.TaskExecutionContext;
import com.cat.simple.process.engine.hook.ProcessLifecycleHook;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.service.ProcessFormService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.runtime.ProcessInstance;
import org.flowable.engine.runtime.ProcessInstanceQuery;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessActionExecutor 六大核心流程动作单元测试")
class ProcessActionExecutorTest {

    @Mock private ObjectProvider<RuntimeService> runtimeServiceProvider;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;
    @Mock private ObjectProvider<List<ProcessLifecycleHook>> lifecycleHooksProvider;
    @Mock private RuntimeService runtimeService;
    @Mock private TaskService taskService;
    @Mock private ProcessLifecycleHook lifecycleHook;
    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessGuard guard;
    @Mock private HandleInfoRecorder recorder;
    @Mock private FlowableFacade flowableFacade;
    @Mock private BpmnModelGetter bpmnModelGetter;
    @Mock private CandidateResolver candidateResolver;
    @Mock private BackEngine backEngine;
    @Mock private ProcessCodeGenerator codeGenerator;
    @Mock private ProcessFormService processFormService;

    private ProcessActionExecutor executor;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProcessInstanceDO.class);
    }

    @BeforeEach
    void setUp() {
        executor = new ProcessActionExecutor(
                runtimeServiceProvider, taskServiceProvider, lifecycleHooksProvider,
                processInstanceMapper, guard, recorder, flowableFacade,
                bpmnModelGetter, candidateResolver, backEngine, codeGenerator, processFormService);
        lenient().when(runtimeServiceProvider.getIfAvailable()).thenReturn(runtimeService);
        lenient().when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        lenient().when(lifecycleHooksProvider.getIfAvailable()).thenReturn(List.of(lifecycleHook));
    }

    @Test
    @DisplayName("start：草稿精确按原版本启动并自动通过 applyNode 节点")
    void startFromDraftUsesExactVersionAndAutoCompletesApplyNode() {
        ProcessStartDTO dto = new ProcessStartDTO();
        dto.setId(7);
        dto.setTitle("采购申请");
        dto.setGlobalFormData(Map.of("amount", 100));

        ProcessInstanceDO draft = new ProcessInstanceDO()
                .setId(7).setProcessDefinitionId(1).setProcessDefinitionVersion("2")
                .setProcessStatus(ProcessStatusEnum.DRAFT.getStatus()).setCreateBy("10");
        ProcessDefinitionDO def = new ProcessDefinitionDO()
                .setId(1).setProcessKey("process_buy").setVersion("2").setStatus("1");
        StartEvent startEvent = new StartEvent();
        startEvent.setId("start1");

        ProcessDefinition deployedDef = mock(ProcessDefinition.class);
        when(deployedDef.getId()).thenReturn("process_buy:2:999");
        ProcessInstance rtInst = mock(ProcessInstance.class);
        when(rtInst.getProcessInstanceId()).thenReturn("fi-7");
        ProcessInstanceQuery rtQuery = mock(ProcessInstanceQuery.class);
        when(runtimeService.createProcessInstanceQuery()).thenReturn(rtQuery);
        when(rtQuery.processInstanceId("fi-7")).thenReturn(rtQuery);
        when(rtQuery.singleResult()).thenReturn(rtInst);

        Task applyTask = mock(Task.class);
        when(applyTask.getId()).thenReturn("t-apply");
        when(applyTask.getTaskDefinitionKey()).thenReturn(ProcessConstants.SPECIAL_NODE_APPLY);
        TaskQuery taskQuery = mock(TaskQuery.class);
        when(taskService.createTaskQuery()).thenReturn(taskQuery);
        when(taskQuery.processInstanceId("fi-7")).thenReturn(taskQuery);
        when(taskQuery.list()).thenReturn(List.of(applyTask));

        when(guard.assertOwnedDraft(7, "10")).thenReturn(draft);
        when(guard.assertDefinitionPublished(1, "2")).thenReturn(def);
        when(codeGenerator.generate()).thenReturn("JB-20261214-0001");
        when(flowableFacade.getStartEvent("process_buy", "2")).thenReturn(startEvent);
        when(flowableFacade.findStartNextUserTasks("process_buy", "2")).thenReturn(List.of());
        when(candidateResolver.resolveAndValidateChooseVariables(any(), any())).thenReturn(Map.of());
        when(bpmnModelGetter.getDeployedDefinition("process_buy", "2")).thenReturn(deployedDef);
        when(runtimeService.startProcessInstanceById("process_buy:2:999", "7", Map.of())).thenReturn(rtInst);
        when(guard.resolveTaskRound(applyTask)).thenReturn(1);

        ProcessInstanceDO started = executor.start(dto, "10");

        assertEquals("fi-7", started.getProcessInstanceId());
        assertEquals(ProcessStatusEnum.ACTIVE.getStatus(), started.getProcessStatus());
        verify(runtimeService).startProcessInstanceById("process_buy:2:999", "7", Map.of());
        verify(taskService).complete("t-apply");
        verify(recorder).recordApply(started, "10");
        verify(lifecycleHook).beforeStart(any());
        verify(lifecycleHook).afterStart(any());
    }

    @Test
    @DisplayName("claim / pass / autoPass / reject / back：凭 taskId 绑定上下文并触发记录与钩子")
    void taskLifecycleActions() {
        ProcessInstanceDO inst = new ProcessInstanceDO()
                .setId(8).setProcessDefinitionId(1).setProcessDefinitionVersion("1").setProcessInstanceId("fi-8");
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("t-1");
        when(task.getTaskDefinitionKey()).thenReturn("u2");
        when(task.getAssignee()).thenReturn("10");
        TaskExecutionContext ctx = new TaskExecutionContext(inst, task, 1);

        // claim
        when(guard.resolveCandidateTaskContext("t-1", "10")).thenReturn(ctx);
        ProcessTaskClaimDTO claimDTO = new ProcessTaskClaimDTO();
        claimDTO.setTaskId("t-1");
        executor.claim(claimDTO, "10");
        verify(taskService).claim("t-1", "10");
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.CLAIM, null, null);
        verify(lifecycleHook).beforeClaim(any());
        verify(lifecycleHook).afterClaim(any());

        // pass
        when(guard.resolveAssigneeTaskContext("t-1", "10")).thenReturn(ctx);
        when(guard.assertDefinitionNotPureDraft(1)).thenReturn(new ProcessDefinitionDO().setId(1).setProcessKey("p1"));
        when(flowableFacade.findNextUserTasks("p1", "1", "u2")).thenReturn(List.of());
        when(candidateResolver.resolveAndValidateChooseVariables(any(), any())).thenReturn(Map.of());
        ProcessTaskPassDTO passDTO = new ProcessTaskPassDTO();
        passDTO.setTaskId("t-1");
        passDTO.setRemark("同意");
        executor.pass(passDTO, "10");
        verify(taskService).complete("t-1", Map.of());
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.PASS, "同意", null);

        // autoPass
        when(guard.resolveSystemTaskContext("t-1")).thenReturn(ctx);
        executor.autoPass("t-1");
        verify(taskService).complete("t-1");
        verify(recorder).recordTaskHandle(eq(inst), eq(task), eq(1), eq("10"), eq(HandleTypeEnum.AUTO_PASS), anyString(), isNull());

        // reject
        ProcessTaskRejectDTO rejectDTO = new ProcessTaskRejectDTO();
        rejectDTO.setTaskId("t-1");
        rejectDTO.setRemark("预算超标");
        executor.reject(rejectDTO, "10");
        verify(runtimeService).deleteProcessInstance("fi-8", "预算超标");
        verify(recorder).recordTaskHandle(inst, task, 1, "10", HandleTypeEnum.REJECT, "预算超标", null);

        // back
        when(backEngine.back(task, "u1")).thenReturn(new BackResult("u1", "初审"));
        ProcessTaskBackDTO backDTO = new ProcessTaskBackDTO();
        backDTO.setTaskId("t-1");
        backDTO.setTargetNodeId("u1");
        backDTO.setRemark("请补充附件");
        executor.back(backDTO, "10");
        verify(recorder).recordBack(inst, task, 1, "10", "请补充附件", "u1", "初审");
    }

}

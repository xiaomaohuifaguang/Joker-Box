package com.cat.simple.process.engine;

import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.engine.back.BackGatewayGuardSupport;
import com.cat.simple.process.engine.back.BackReturnStackManager;
import com.cat.simple.process.engine.bpmn.BpmnModelGetter;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.engine.recorder.HandleInfoRecorder;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.HandleTypeEnum;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.vo.BackConfigVO;
import org.flowable.engine.HistoryService;
import org.flowable.engine.RuntimeService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.DelegationState;
import org.flowable.task.api.Task;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("BackEngine、ProcessGuard、HandleInfoRecorder 与单号生成器单元测试")
class BackEngineAndGuardTest {

    @Mock private FlowableFacade flowableFacade;
    @Mock private BpmnModelGetter bpmnModelGetter;
    @Mock private CandidateResolver candidateResolver;
    @Mock private ObjectProvider<HistoryService> historyServiceProvider;
    @Mock private ObjectProvider<RuntimeService> runtimeServiceProvider;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;
    @Mock private BackReturnStackManager stackManager;
    @Mock private BackGatewayGuardSupport gatewayGuardSupport;
    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessDefinitionMapper processDefinitionMapper;
    @Mock private ProcessHandleInfoMapper handleInfoMapper;
    @Mock private CacheService cacheService;

    @Test
    @DisplayName("BackEngine：节点未开启驳回时优先报“未开启驳回”（修复旧版校验顺序倒置）")
    void backThrowsAllowBackFirst() {
        BackEngine engine = new BackEngine(flowableFacade, bpmnModelGetter, candidateResolver,
                historyServiceProvider, runtimeServiceProvider, taskServiceProvider,
                stackManager, gatewayGuardSupport, handleInfoMapper);
        Task task = mock(Task.class);
        ApprovalContext ctx = new ApprovalContext(AssigneeStrategyEnum.RANDOM, ApprovalModeEnum.SINGLE, null,
                CandidatePoolRule.EMPTY,
                java.math.BigDecimal.ONE, java.math.BigDecimal.ONE, java.util.List.of(), null, null, null);
        when(flowableFacade.getApprovalContext(task)).thenReturn(ctx);
        when(flowableFacade.toBackConfig(ctx)).thenReturn(new BackConfigVO().setAllowBack(false));

        BaseBusinessException ex = assertThrows(BaseBusinessException.class, () -> engine.back(task, null));
        assertTrue(ex.getMessage().contains("未开启驳回"));
    }

    @Test
    @DisplayName("ProcessGuard：草稿越权返回 403，非草稿拦截")
    void guardAssertsOwnedDraft() {
        ProcessGuard guard = new ProcessGuard(processInstanceMapper, processDefinitionMapper,
                taskServiceProvider, runtimeServiceProvider);
        ProcessInstanceDO draft = new ProcessInstanceDO()
                .setId(1).setProcessStatus(ProcessStatusEnum.DRAFT.getStatus()).setCreateBy("10");
        when(processInstanceMapper.selectById(1)).thenReturn(draft);

        assertEquals(draft, guard.assertOwnedDraft(1, "10"));
        BaseBusinessException forbidden = assertThrows(BaseBusinessException.class,
                () -> guard.assertOwnedDraft(1, "99"));
        assertEquals(403, forbidden.getCode());
    }

    @Test
    @DisplayName("ProcessGuard：PENDING 委派任务被普通办理入口拦截，仅允许 resolvePendingDelegatedTaskContext 放行")
    void guardEnforcesPendingDelegationBoundaries() {
        ProcessGuard guard = new ProcessGuard(processInstanceMapper, processDefinitionMapper,
                taskServiceProvider, runtimeServiceProvider);
        TaskService taskService = mock(TaskService.class);
        TaskQuery query = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(query);
        when(query.taskId("t-pending")).thenReturn(query);
        when(query.taskAssignee("15")).thenReturn(query);

        Task pendingTask = mock(Task.class);
        when(pendingTask.getDelegationState()).thenReturn(DelegationState.PENDING);
        when(pendingTask.getProcessInstanceId()).thenReturn("fi-1");
        when(query.singleResult()).thenReturn(pendingTask);

        BaseBusinessException blocked = assertThrows(BaseBusinessException.class,
                () -> guard.resolveAssigneeTaskContext("t-pending", "15"));
        assertTrue(blocked.getMessage().contains("回复委派"));

        when(processInstanceMapper.selectOne(any())).thenReturn(
                new ProcessInstanceDO().setId(1).setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus()));
        assertEquals(pendingTask, guard.resolvePendingDelegatedTaskContext("t-pending", "15").task());

        // 非 PENDING 任务调用 resolvePendingDelegatedTaskContext 应被拒绝
        Task normalTask = mock(Task.class);
        when(normalTask.getDelegationState()).thenReturn(null);
        when(query.singleResult()).thenReturn(normalTask);
        BaseBusinessException notPending = assertThrows(BaseBusinessException.class,
                () -> guard.resolvePendingDelegatedTaskContext("t-pending", "15"));
        assertTrue(notPending.getMessage().contains("非待回复委派状态"));
    }

    @Test
    @DisplayName("HandleInfoRecorder：驳回 extra 含引号时经 Jackson 正确转义为合法 JSON")
    void recorderEscapesBackExtraJson() {
        HandleInfoRecorder recorder = new HandleInfoRecorder(handleInfoMapper, processDefinitionMapper, flowableFacade);
        ProcessInstanceDO instance = new ProcessInstanceDO().setId(5);
        Task task = mock(Task.class);
        when(task.getId()).thenReturn("task-1");
        when(task.getName()).thenReturn("审批");
        when(task.getTaskDefinitionKey()).thenReturn("u2");

        recorder.recordTaskHandle(instance, task, 2, "10", HandleTypeEnum.BACK, "退回重填",
                java.util.Map.of("targetNodeId", "u1", "targetNodeName", "带\"引号\"节点"));

        ArgumentCaptor<ProcessHandleInfoDO> captor = ArgumentCaptor.forClass(ProcessHandleInfoDO.class);
        verify(handleInfoMapper).insert(captor.capture());
        String extra = captor.getValue().getExtra();
        assertNotNull(extra);
        assertTrue(extra.contains("\\\"引号\\\""));
        assertEquals(2, captor.getValue().getRound());
    }

    @Test
    @DisplayName("ProcessCodeGenerator：首次自增写入 48 小时 TTL 并格式化单号")
    void codeGeneratorSetsTtlOnFirstIncrement() {
        when(cacheService.increment(anyString(), eq(1L))).thenReturn(1L);
        ProcessCodeGenerator generator = new ProcessCodeGenerator(cacheService);

        String code = generator.generate();
        assertTrue(code.matches("^JB-\\d{8}-0001$"));
        verify(cacheService).expire(anyString(), eq(ProcessConstants.PROCESS_CODE_SEQ.ttl()));
    }

}

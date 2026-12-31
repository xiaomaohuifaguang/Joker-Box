package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.engine.action.ProcessActionDispatcher;
import com.cat.simple.process.engine.back.BackEngine;
import com.cat.simple.process.mapper.ProcessTaskMapper;
import com.cat.simple.process.model.dto.ApprovalTaskQueryDTO;
import com.cat.simple.process.model.dto.ProcessQueryBaseDTO;
import com.cat.simple.process.model.dto.ProcessTaskBackDTO;
import com.cat.simple.process.model.dto.ProcessTaskClaimDTO;
import com.cat.simple.process.model.dto.ProcessTaskPassDTO;
import com.cat.simple.process.model.dto.ProcessTaskRejectDTO;
import com.cat.simple.process.model.entity.ProcessTaskRow;
import com.cat.simple.process.model.vo.ApprovalTaskCountsVO;
import com.cat.simple.process.model.vo.BackConfigVO;
import com.cat.simple.process.model.vo.BackTargetNodeVO;
import com.cat.simple.process.model.vo.ProcessTaskVO;
import com.cat.simple.system.service.PermissionService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessTaskServiceImpl 单元测试")
class ProcessTaskServiceImplTest {

    @Mock private ProcessActionDispatcher actionDispatcher;
    @Mock private BackEngine backEngine;
    @Mock private ProcessTaskMapper processTaskMapper;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private PermissionService permissionService;

    private ProcessTaskServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessTaskServiceImpl(
                actionDispatcher, backEngine, processTaskMapper, userNameHelper, permissionService);
        LoginUser user = new LoginUser().setUserId(10).setUsername("u10").setAdmin(false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("queryApplicationTaskPage：校验申请中心分类权并映射 ProcessTaskVO（含 instanceId 与 taskCreateTime）")
    void queryApplicationTaskPageChecksPermissionAndMapsTaskVo() {
        when(permissionService.hasCode("process:application:default")).thenReturn(true);
        LocalDateTime taskTime = LocalDateTime.of(2026, 12, 31, 9, 30);
        Page<ProcessTaskRow> mpPage = new Page<>(1, 10, 1);
        mpPage.setRecords(List.of(new ProcessTaskRow()
                .setTaskId("t-100").setTaskName("申请人").setTaskDefinitionKey("applyNode")
                .setTaskCreateTime(taskTime).setInstanceId(55).setProcessCategory("default")
                .setTitle("请假单").setCreateBy("10")));
        when(processTaskMapper.selectApplyPendingTaskPage(any(), any(), eq("10"))).thenReturn(mpPage);
        when(userNameHelper.resolveUserNames(List.of("10"))).thenReturn(Map.of("10", "张三"));

        ProcessQueryBaseDTO query = new ProcessQueryBaseDTO().setProcessCategory("default");
        PageResult<ProcessTaskVO> page = service.queryApplicationTaskPage(query);
        assertEquals(1, page.getRecords().size());
        ProcessTaskVO vo = page.getRecords().get(0);
        assertEquals("t-100", vo.getTaskId());
        assertEquals(55, vo.getInstanceId());
        assertEquals(taskTime, vo.getTaskCreateTime());
        assertEquals("默认分类", vo.getProcessCategoryName());
        assertEquals("张三", vo.getCreateByName());

        when(permissionService.hasCode("process:application:oa")).thenReturn(false);
        ProcessQueryBaseDTO denied = new ProcessQueryBaseDTO().setProcessCategory("oa");
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> service.queryApplicationTaskPage(denied));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("queryApprovalTaskPage 与 getApprovalCounts：按 todo/to_claim 分发、拦截非法视角与越权分类")
    void queryApprovalTasksAndCounts() {
        when(permissionService.hasCode("process:approval:oa")).thenReturn(true);
        Page<ProcessTaskRow> emptyPage = new Page<>(1, 10, 0);
        emptyPage.setRecords(List.of());
        when(processTaskMapper.selectApprovalTodoTaskPage(any(), any(), eq("10"))).thenReturn(emptyPage);
        when(processTaskMapper.selectApprovalToClaimTaskPage(any(), any(), eq("10"))).thenReturn(emptyPage);

        // 缺省 tab 默认 todo
        ApprovalTaskQueryDTO todoQuery = new ApprovalTaskQueryDTO();
        todoQuery.setProcessCategory("oa");
        service.queryApprovalTaskPage(todoQuery);
        verify(processTaskMapper).selectApprovalTodoTaskPage(any(), any(), eq("10"));

        ApprovalTaskQueryDTO claimQuery = new ApprovalTaskQueryDTO().setTab("to_claim");
        claimQuery.setProcessCategory("oa");
        service.queryApprovalTaskPage(claimQuery);
        verify(processTaskMapper).selectApprovalToClaimTaskPage(any(), any(), eq("10"));

        ApprovalTaskQueryDTO badTab = new ApprovalTaskQueryDTO().setTab("invalid");
        badTab.setProcessCategory("oa");
        assertThrows(BaseBusinessException.class, () -> service.queryApprovalTaskPage(badTab));

        when(processTaskMapper.countApprovalTodoTasks("oa", "10")).thenReturn(3L);
        when(processTaskMapper.countApprovalToClaimTasks("oa", "10")).thenReturn(4L);
        ApprovalTaskCountsVO counts = service.getApprovalCounts("oa");
        assertEquals(3L, counts.getTodo());
        assertEquals(4L, counts.getToClaim());

        when(permissionService.hasCode("process:approval:default")).thenReturn(false);
        BaseBusinessException ex = assertThrows(BaseBusinessException.class,
                () -> service.getApprovalCounts("default"));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("任务动作与驳回配置查询正确委派给 ProcessActionDispatcher 与 BackEngine")
    void taskActionsAndBackQueriesDelegateCleanly() {
        ProcessTaskClaimDTO claim = new ProcessTaskClaimDTO();
        ProcessTaskPassDTO pass = new ProcessTaskPassDTO();
        ProcessTaskRejectDTO reject = new ProcessTaskRejectDTO();
        ProcessTaskBackDTO back = new ProcessTaskBackDTO();

        service.claim(claim);
        service.pass(pass);
        service.reject(reject);
        service.back(back);

        verify(actionDispatcher).dispatch(claim, "10");
        verify(actionDispatcher).dispatch(pass, "10");
        verify(actionDispatcher).dispatch(reject, "10");
        verify(actionDispatcher).dispatch(back, "10");

        when(backEngine.buildBackConfig("t-1")).thenReturn(new BackConfigVO().setAllowBack(true));
        when(backEngine.getAvailableBackTargets("t-1")).thenReturn(List.of(new BackTargetNodeVO("u1", "初审")));
        assertTrue(service.getBackConfig("t-1").isAllowBack());
        assertEquals(1, service.getAvailableBackTargets("t-1").size());
    }

}

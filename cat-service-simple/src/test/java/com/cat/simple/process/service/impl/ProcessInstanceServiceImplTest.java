package com.cat.simple.process.service.impl;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.ProcessActionExecutor;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ProcessStatusEnum;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessHandleInfoMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.model.dto.ProcessStartDTO;
import com.cat.simple.process.model.entity.ProcessHandleInfoDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceRow;
import com.cat.simple.process.model.vo.ProcessInstanceDetailVO;
import com.cat.simple.process.model.vo.ProcessInstanceVO;
import com.cat.simple.process.model.vo.ProcessTrackVO;
import com.cat.simple.process.service.ProcessFormService;
import org.flowable.engine.TaskService;
import org.flowable.task.api.TaskQuery;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessInstanceServiceImpl 单元测试")
class ProcessInstanceServiceImplTest {

    @Mock private ProcessActionExecutor actionExecutor;
    @Mock private ProcessGuard guard;
    @Mock private ProcessInstanceMapper processInstanceMapper;
    @Mock private ProcessDefinitionMapper processDefinitionMapper;
    @Mock private ProcessHandleInfoMapper processHandleInfoMapper;
    @Mock private FlowableFacade flowableFacade;
    @Mock private ProcessFormService processFormService;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private ObjectProvider<TaskService> taskServiceProvider;

    private ProcessInstanceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ProcessInstanceServiceImpl(
                actionExecutor, guard, processInstanceMapper, processDefinitionMapper,
                processHandleInfoMapper, flowableFacade, processFormService,
                userNameHelper, taskServiceProvider);
        loginAs(10, false);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("start：同步发起流程并返回带申请人昵称的实例视图")
    void startReturnsInstanceSynchronously() {
        ProcessStartDTO dto = new ProcessStartDTO();
        dto.setProcessDefinitionId(1);
        dto.setTitle("请假单");
        when(actionExecutor.start(dto, "10")).thenReturn(new ProcessInstanceDO()
                .setId(88).setTitle("请假单").setCode("JB-20261214-0001")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus()).setCreateBy("10"));
        when(userNameHelper.resolveUserNames(List.of("10"))).thenReturn(Map.of("10", "张三"));

        ProcessInstanceVO vo = service.start(dto);
        assertEquals(88, vo.getId());
        assertEquals("JB-20261214-0001", vo.getCode());
        assertEquals("张三", vo.getCreateByName());
    }

    @Test
    @DisplayName("info：无关普通用户查看他人流程返回 403 越权拦截")
    void infoDeniesUnrelatedUser() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(50)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-50")
                .setProcessStatus(ProcessStatusEnum.ACTIVE.getStatus())
                .setCreateBy("20");
        when(processInstanceMapper.selectInstanceById(50)).thenReturn(row);

        TaskService taskService = mock(TaskService.class);
        TaskQuery taskQuery = mock(TaskQuery.class);
        when(taskServiceProvider.getIfAvailable()).thenReturn(taskService);
        when(taskService.createTaskQuery()).thenReturn(taskQuery);
        when(taskQuery.processInstanceId("fi-50")).thenReturn(taskQuery);
        when(taskQuery.taskCandidateOrAssigned("10")).thenReturn(taskQuery);
        when(taskQuery.count()).thenReturn(0L);
        when(processHandleInfoMapper.selectCount(any())).thenReturn(0L);

        BaseBusinessException ex = assertThrows(BaseBusinessException.class, () -> service.info(50, null));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("info：发起人可正常查看实例与轨迹，批量回填处理人昵称")
    void infoAllowsOwnerAndPopulatesTrackNames() {
        ProcessInstanceRow row = new ProcessInstanceRow()
                .setId(51)
                .setProcessDefinitionId(1)
                .setProcessDefinitionVersion("1")
                .setProcessInstanceId("fi-51")
                .setProcessStatus(ProcessStatusEnum.COMPLETED.getStatus())
                .setCreateBy("10");
        when(processInstanceMapper.selectInstanceById(51)).thenReturn(row);
        when(flowableFacade.getProcessTrack("fi-51")).thenReturn(new ProcessTrackVO());
        when(processHandleInfoMapper.selectByProcessInstanceId(51)).thenReturn(List.of(
                new ProcessHandleInfoDO().setId(1).setProcessInstanceId(51)
                        .setTaskDefinitionKey("start1").setHandleUser("10").setHandleType("apply").setRound(1)
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        ProcessInstanceDetailVO vo = service.info(51, null);
        assertEquals("张三", vo.getCreateByName());
        assertNotNull(vo.getProcessTrack());
        assertEquals("张三", vo.getProcessTrack().getProcessHandleInfoList().get(0).getHandleUserName());
    }

    private void loginAs(int userId, boolean admin) {
        LoginUser user = new LoginUser().setUserId(userId).setUsername("u" + userId).setAdmin(admin);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

}

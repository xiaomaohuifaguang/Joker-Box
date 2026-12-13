package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.bpmn.BpmnBuildResult;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.mapper.ProcessDefinitionBytearrayMapper;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionBytearrayDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.service.ProcessFormService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.engine.RepositoryService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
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
@DisplayName("ProcessDefinitionServiceImpl 单元测试")
class ProcessDefinitionServiceImplTest {

    @Mock private ProcessDefinitionMapper definitionMapper;
    @Mock private ProcessDefinitionBytearrayMapper bytearrayMapper;
    @Mock private ProcessDefinitionFormMapper definitionFormMapper;
    @Mock private ProcessNodeFieldPermissionMapper fieldPermissionMapper;
    @Mock private ProcessGatewayConditionMapper gatewayConditionMapper;
    @Mock private ProcessGatewayConditionNodeMapper gatewayConditionNodeMapper;
    @Mock private ObjectProvider<RepositoryService> repositoryServiceProvider;
    @Mock private FlowableFacade flowableFacade;
    @Mock private GatewayConditionValidator gatewayConditionValidator;
    @Mock private GatewayConditionEngine gatewayConditionEngine;
    @Mock private ProcessFormService processFormService;
    @Mock private ProcessGuard guard;
    @Mock private ProcessUserNameHelper userNameHelper;

    private ProcessDefinitionServiceImpl service;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProcessGatewayConditionDO.class);
        TableInfoHelper.initTableInfo(assistant, ProcessDefinitionBytearrayDO.class);
    }

    @BeforeEach
    void setUp() {
        service = new ProcessDefinitionServiceImpl(
                definitionMapper, bytearrayMapper, definitionFormMapper, fieldPermissionMapper,
                gatewayConditionMapper, gatewayConditionNodeMapper, repositoryServiceProvider,
                flowableFacade, gatewayConditionValidator, gatewayConditionEngine,
                processFormService, guard, userNameHelper);
        LoginUser user = new LoginUser().setUserId(10).setUsername("tester").setAdmin(false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("add：非法流程分类被拦截，合法草稿调用网关校验并入库")
    void addValidatesCategoryAndPersistsDraft() {
        ProcessDefinitionCreateDTO bad = new ProcessDefinitionCreateDTO()
                .setProcessName("测试").setProcessCategory("invalid").setRawData(new RawData());
        assertThrows(BaseBusinessException.class, () -> service.add(bad));

        ProcessDefinitionCreateDTO dto = new ProcessDefinitionCreateDTO()
                .setProcessName("请假流程").setProcessCategory("oa").setRawData(new RawData());
        when(flowableFacade.buildBpmn(any(), any(), any(), any(), any()))
                .thenReturn(new BpmnBuildResult(new BpmnModel(), "<xml/>", List.of(), List.of(), List.of()));
        doAnswer(inv -> {
            ProcessDefinitionDO entity = inv.getArgument(0);
            entity.setId(100);
            return 1;
        }).when(definitionMapper).insert(any(ProcessDefinitionDO.class));
        when(definitionMapper.selectById(100)).thenReturn(new ProcessDefinitionDO()
                .setId(100).setProcessKey("process_abc").setProcessName("请假流程")
                .setStatus(ProcessConstants.DEF_STATUS_DRAFT).setVersion(ProcessConstants.VERSION_DRAFT).setCreateBy("10"));
        when(bytearrayMapper.selectOne(any())).thenReturn(new ProcessDefinitionBytearrayDO()
                .setProcessDefinitionId(100).setVersion(ProcessConstants.VERSION_DRAFT).setRawData(new RawData()));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "测试员"));

        ProcessDefinitionVO vo = service.add(dto);
        assertEquals(100, vo.getId());
        assertEquals("测试员", vo.getCreateByName());
        verify(gatewayConditionValidator).validate(any());
        verify(processFormService).saveDraftBindings(eq(100), any(), any(), any(), eq("10"));
    }

    @Test
    @DisplayName("rollback：回滚历史版本时同步将主表 status 置为 0 且 version 置为 DRAFT")
    void rollbackResetsVersionToDraft() {
        ProcessDefinitionDO def = new ProcessDefinitionDO()
                .setId(1).setProcessKey("p1").setStatus("1").setVersion("3").setCreateBy("10");
        when(definitionMapper.selectById(1)).thenReturn(def);
        when(bytearrayMapper.selectOne(any())).thenReturn(new ProcessDefinitionBytearrayDO()
                .setProcessDefinitionId(1).setVersion("2"));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "管理员"));

        service.rollback(new ProcessDefinitionRollbackDTO().setId(1).setVersion("2"));

        ArgumentCaptor<ProcessDefinitionDO> captor = ArgumentCaptor.forClass(ProcessDefinitionDO.class);
        verify(definitionMapper).updateById(captor.capture());
        assertEquals(ProcessConstants.DEF_STATUS_DRAFT, captor.getValue().getStatus());
        assertEquals(ProcessConstants.VERSION_DRAFT, captor.getValue().getVersion());
        verify(bytearrayMapper).copyVersion(1, "2", ProcessConstants.VERSION_DRAFT);
    }

    @Test
    @DisplayName("versionList：按数字版本号降序排序（10 排在 2 前面）")
    void versionListSortedNumericallyDesc() {
        when(bytearrayMapper.selectList(any())).thenReturn(List.of(
                new ProcessDefinitionBytearrayDO().setId(1L).setProcessDefinitionId(1).setVersion("2").setCreateBy("10"),
                new ProcessDefinitionBytearrayDO().setId(2L).setProcessDefinitionId(1).setVersion("10").setCreateBy("10"),
                new ProcessDefinitionBytearrayDO().setId(3L).setProcessDefinitionId(1).setVersion("1").setCreateBy("10")
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        List<ProcessDefinitionVersionVO> versions = service.versionList(1);
        assertEquals(List.of("10", "2", "1"), versions.stream().map(ProcessDefinitionVersionVO::getVersion).toList());
        assertEquals("张三", versions.get(0).getCreateByName());
    }

    @Test
    @DisplayName("remove：曾发布过的草稿不允许删除")
    void removeRejectsPreviouslyPublishedDefinition() {
        when(definitionMapper.selectById(1)).thenReturn(new ProcessDefinitionDO()
                .setId(1).setStatus(ProcessConstants.DEF_STATUS_DRAFT).setVersion(ProcessConstants.VERSION_DRAFT));
        when(bytearrayMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BaseBusinessException.class, () -> service.remove(1));
        verify(definitionMapper, never()).deleteById(any(Integer.class));
    }

}

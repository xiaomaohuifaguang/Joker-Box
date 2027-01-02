package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.bpmn.BpmnBuildResult;
import com.cat.simple.process.engine.bpmn.ProcessDefinitionValidator;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.exception.ProcessValidationException;
import com.cat.simple.process.mapper.ProcessDefinitionContentMapper;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessDefinitionVersionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.designer.RawData;
import com.cat.simple.process.model.dto.CandidatePoolPreviewDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionValidateDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionContentDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessDefinitionVersionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import com.cat.simple.process.model.vo.ProcessValidationIssueVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.PermissionService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.flowable.bpmn.model.BpmnModel;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.DeploymentBuilder;
import org.flowable.engine.repository.ProcessDefinition;
import org.flowable.engine.repository.ProcessDefinitionQuery;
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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessDefinitionServiceImpl 单元测试")
class ProcessDefinitionServiceImplTest {

    @Mock private ProcessDefinitionMapper definitionMapper;
    @Mock private ProcessDefinitionVersionMapper versionMapper;
    @Mock private ProcessDefinitionContentMapper contentMapper;
    @Mock private ProcessDefinitionFormMapper definitionFormMapper;
    @Mock private ProcessNodeFieldPermissionMapper fieldPermissionMapper;
    @Mock private ProcessGatewayConditionMapper gatewayConditionMapper;
    @Mock private ProcessGatewayConditionNodeMapper gatewayConditionNodeMapper;
    @Mock private ObjectProvider<RepositoryService> repositoryServiceProvider;
    @Mock private FlowableFacade flowableFacade;
    @Mock private ProcessDefinitionValidator processDefinitionValidator;
    @Mock private GatewayConditionEngine gatewayConditionEngine;
    @Mock private ProcessFormService processFormService;
    @Mock private ProcessGuard guard;
    @Mock private CandidateResolver candidateResolver;
    @Mock private TaskAssigneeScopeResolver scopeResolver;
    @Mock private ProcessUserNameHelper userNameHelper;
    @Mock private PermissionService permissionService;

    private ProcessDefinitionServiceImpl service;

    @BeforeAll
    static void initMybatisLambdaCache() {
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, ProcessGatewayConditionDO.class);
        TableInfoHelper.initTableInfo(assistant, ProcessDefinitionVersionDO.class);
    }

    @BeforeEach
    void setUp() {
        service = new ProcessDefinitionServiceImpl(
                definitionMapper, versionMapper, contentMapper, definitionFormMapper, fieldPermissionMapper,
                gatewayConditionMapper, gatewayConditionNodeMapper, repositoryServiceProvider,
                flowableFacade, processDefinitionValidator, gatewayConditionEngine,
                processFormService, guard, candidateResolver, scopeResolver, userNameHelper, permissionService);
        LoginUser user = new LoginUser().setUserId(10).setUsername("tester").setAdmin(false);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(user, null, List.of()));
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("add：非法流程分类被拦截，合法草稿分别写入版本元数据表与内容大字段表（共享主键）")
    void addValidatesCategoryAndPersistsDraft() {
        ProcessDefinitionCreateDTO bad = new ProcessDefinitionCreateDTO()
                .setProcessName("测试").setProcessCategory("invalid").setRawData(new RawData());
        assertThrows(BaseBusinessException.class, () -> service.add(bad));

        RawData rawData = new RawData();
        ProcessDefinitionCreateDTO dto = new ProcessDefinitionCreateDTO()
                .setProcessName("请假流程").setProcessCategory("oa").setRawData(rawData);
        when(flowableFacade.buildBpmn(any(), any(), any(), any(), any()))
                .thenReturn(new BpmnBuildResult(new BpmnModel(), "<xml/>", List.of(), List.of(), List.of()));
        doAnswer(inv -> {
            ProcessDefinitionDO entity = inv.getArgument(0);
            entity.setId(100);
            return 1;
        }).when(definitionMapper).insert(any(ProcessDefinitionDO.class));
        doAnswer(inv -> {
            ProcessDefinitionVersionDO version = inv.getArgument(0);
            version.setId(1001L);
            return 1;
        }).when(versionMapper).insert(any(ProcessDefinitionVersionDO.class));
        when(definitionMapper.selectById(100)).thenReturn(new ProcessDefinitionDO()
                .setId(100).setProcessKey("process_abc").setProcessName("请假流程")
                .setStatus(ProcessConstants.DEF_STATUS_DRAFT).setVersion(ProcessConstants.VERSION_DRAFT).setCreateBy("10"));
        when(versionMapper.selectOne(any())).thenReturn(new ProcessDefinitionVersionDO()
                .setId(1001L).setProcessDefinitionId(100).setVersion(ProcessConstants.VERSION_DRAFT).setVersionNum(0));
        when(contentMapper.selectById(1001L)).thenReturn(new ProcessDefinitionContentDO()
                .setVersionId(1001L).setProcessDefinitionId(100).setRawData(rawData));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "测试员"));

        ProcessDefinitionDetailVO vo = service.add(dto);
        assertEquals(100, vo.getId());
        assertEquals("测试员", vo.getCreateByName());
        assertSame(rawData, vo.getRawData());

        ArgumentCaptor<ProcessDefinitionVersionDO> verCaptor = ArgumentCaptor.forClass(ProcessDefinitionVersionDO.class);
        verify(versionMapper).insert(verCaptor.capture());
        assertEquals(ProcessConstants.VERSION_DRAFT, verCaptor.getValue().getVersion());
        assertEquals(0, verCaptor.getValue().getVersionNum());

        ArgumentCaptor<ProcessDefinitionContentDO> contentCaptor = ArgumentCaptor.forClass(ProcessDefinitionContentDO.class);
        verify(contentMapper).insert(contentCaptor.capture());
        assertEquals(1001L, contentCaptor.getValue().getVersionId());
        assertEquals(100, contentCaptor.getValue().getProcessDefinitionId());
        assertSame(rawData, contentCaptor.getValue().getRawData());

        verifyNoInteractions(processDefinitionValidator);
        verify(processFormService).saveDraftBindings(eq(100), any(), any(), any(), eq("10"));
    }

    @Test
    @DisplayName("validate：只读预校验直接委托 ProcessDefinitionValidator，不触碰数据库与 Flowable")
    void validateIsReadOnly() {
        ProcessValidationResultVO expected = ProcessValidationResultVO.of(
                List.of(ProcessValidationIssueVO.global("topology", "缺少开始事件")), List.of());
        when(processDefinitionValidator.validate(any(), any(), any(), any(), any(), any()))
                .thenReturn(new ProcessDefinitionValidator.ValidationOutcome(expected, null));

        ProcessValidationResultVO result = service.validate(new ProcessDefinitionValidateDTO()
                .setProcessName("测试").setProcessCategory("oa").setRawData(new RawData()));

        assertFalse(result.isValid());
        assertEquals(1, result.getErrors().size());
        verifyNoInteractions(definitionMapper, versionMapper, contentMapper, repositoryServiceProvider);
    }

    @Test
    @DisplayName("deploy：强校验未通过时抛出 ProcessValidationException 且不调用 Flowable 部署")
    void deployThrowsStructuredValidationExceptionWhenInvalid() {
        RawData rawData = new RawData();
        when(definitionMapper.selectById(1)).thenReturn(new ProcessDefinitionDO()
                .setId(1).setProcessKey("p1").setProcessName("测试").setProcessCategory("oa")
                .setStatus(ProcessConstants.DEF_STATUS_DRAFT).setVersion(ProcessConstants.VERSION_DRAFT));
        when(versionMapper.selectOne(any())).thenReturn(new ProcessDefinitionVersionDO()
                .setId(10L).setProcessDefinitionId(1).setVersion(ProcessConstants.VERSION_DRAFT).setVersionNum(0));
        when(contentMapper.selectById(10L)).thenReturn(new ProcessDefinitionContentDO()
                .setVersionId(10L).setProcessDefinitionId(1).setRawData(rawData));

        ProcessValidationResultVO invalid = ProcessValidationResultVO.of(
                List.of(ProcessValidationIssueVO.node("u1", "审批", "candidatePool", "未配置候选人")),
                List.of(ProcessValidationIssueVO.node("gw1", "分叉", "defaultFlow", "未配置默认分支")));
        when(processDefinitionValidator.validate(any(), any(), any(), any(), any(), any()))
                .thenReturn(new ProcessDefinitionValidator.ValidationOutcome(invalid, null));

        ProcessValidationException ex = assertThrows(ProcessValidationException.class, () -> service.deploy(1, null));
        assertEquals(1, ex.getErrors().size());
        assertEquals(1, ex.getWarnings().size());
        verifyNoInteractions(repositoryServiceProvider);
    }

    @Test
    @DisplayName("deploy：记录 versionNum、Flowable 引擎映射 ID 与发布说明，写入内容表并清理 DRAFT")
    void deployRecordsVersionMetadataContentAndCleansDraft() {
        RawData rawData = new RawData();
        ProcessDefinitionDO definition = new ProcessDefinitionDO()
                .setId(1).setProcessKey("process_leave").setProcessName("请假流程")
                .setProcessCategory("oa").setStatus(ProcessConstants.DEF_STATUS_DRAFT)
                .setVersion(ProcessConstants.VERSION_DRAFT).setCreateBy("10");
        ProcessDefinitionVersionDO draftVersion = new ProcessDefinitionVersionDO()
                .setId(10L).setProcessDefinitionId(1).setVersion(ProcessConstants.VERSION_DRAFT).setVersionNum(0);
        ProcessDefinitionContentDO draftContent = new ProcessDefinitionContentDO()
                .setVersionId(10L).setProcessDefinitionId(1).setRawData(rawData);

        when(definitionMapper.selectById(1)).thenReturn(definition);
        // 第 1 次查 DRAFT，第 2 次 deleteVersionArtifacts 查 DRAFT，第 3 次 info 查新发布版本 "2"
        ProcessDefinitionVersionDO publishedLoaded = new ProcessDefinitionVersionDO()
                .setId(20L).setProcessDefinitionId(1).setVersion("2").setVersionNum(2)
                .setFlowableDeploymentId("dep-99").setFlowableProcDefId("process_leave:2:88")
                .setPublishRemark("新增会签节点");
        when(versionMapper.selectOne(any())).thenReturn(draftVersion, draftVersion, publishedLoaded);
        when(contentMapper.selectById(10L)).thenReturn(draftContent);
        when(contentMapper.selectById(20L)).thenReturn(new ProcessDefinitionContentDO()
                .setVersionId(20L).setProcessDefinitionId(1).setRawData(rawData)
                .setXml("<definitions/>".getBytes(StandardCharsets.UTF_8)));
        BpmnBuildResult buildResult = new BpmnBuildResult(
                new BpmnModel(), "<definitions/>", List.of(), List.of(), List.of());
        when(processDefinitionValidator.validate(any(), any(), any(), any(), any(), any()))
                .thenReturn(new ProcessDefinitionValidator.ValidationOutcome(
                        ProcessValidationResultVO.of(List.of(), List.of()), buildResult));

        RepositoryService repositoryService = mock(RepositoryService.class);
        DeploymentBuilder deploymentBuilder = mock(DeploymentBuilder.class);
        Deployment deployment = mock(Deployment.class);
        ProcessDefinitionQuery pdQuery = mock(ProcessDefinitionQuery.class);
        ProcessDefinition deployedPd = mock(ProcessDefinition.class);
        when(repositoryServiceProvider.getIfAvailable()).thenReturn(repositoryService);
        when(repositoryService.createDeployment()).thenReturn(deploymentBuilder);
        when(deploymentBuilder.addBpmnModel(anyString(), any())).thenReturn(deploymentBuilder);
        when(deploymentBuilder.name(any())).thenReturn(deploymentBuilder);
        when(deploymentBuilder.category(any())).thenReturn(deploymentBuilder);
        when(deploymentBuilder.key(any())).thenReturn(deploymentBuilder);
        when(deploymentBuilder.deploy()).thenReturn(deployment);
        when(deployment.getId()).thenReturn("dep-99");
        when(repositoryService.createProcessDefinitionQuery()).thenReturn(pdQuery);
        when(pdQuery.processDefinitionKey("process_leave")).thenReturn(pdQuery);
        when(pdQuery.latestVersion()).thenReturn(pdQuery);
        when(pdQuery.singleResult()).thenReturn(deployedPd);
        when(deployedPd.getVersion()).thenReturn(2);
        when(deployedPd.getId()).thenReturn("process_leave:2:88");

        doAnswer(inv -> {
            ProcessDefinitionVersionDO v = inv.getArgument(0);
            v.setId(20L);
            return 1;
        }).when(versionMapper).insert(any(ProcessDefinitionVersionDO.class));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "管理员"));

        ProcessDefinitionDetailVO vo = service.deploy(1, "  新增会签节点  ");
        assertEquals("2", vo.getVersion());
        assertEquals("<definitions/>", vo.getXmlStr());

        ArgumentCaptor<ProcessDefinitionVersionDO> verCaptor = ArgumentCaptor.forClass(ProcessDefinitionVersionDO.class);
        verify(versionMapper).insert(verCaptor.capture());
        ProcessDefinitionVersionDO savedVer = verCaptor.getValue();
        assertEquals("2", savedVer.getVersion());
        assertEquals(2, savedVer.getVersionNum());
        assertEquals("dep-99", savedVer.getFlowableDeploymentId());
        assertEquals("process_leave:2:88", savedVer.getFlowableProcDefId());
        assertEquals("新增会签节点", savedVer.getPublishRemark());

        ArgumentCaptor<ProcessDefinitionContentDO> contentCaptor = ArgumentCaptor.forClass(ProcessDefinitionContentDO.class);
        verify(contentMapper).insert(contentCaptor.capture());
        assertEquals(20L, contentCaptor.getValue().getVersionId());
        assertArrayEquals("<definitions/>".getBytes(StandardCharsets.UTF_8), contentCaptor.getValue().getXml());

        verify(contentMapper).deleteById(10L);
        verify(versionMapper).deleteById(10L);
    }

    @Test
    @DisplayName("rollback：回滚历史版本时复制内容到全新 DRAFT 并重置主表 status=0、version=DRAFT")
    void rollbackResetsVersionToDraft() {
        RawData targetRaw = new RawData();
        ProcessDefinitionDO def = new ProcessDefinitionDO()
                .setId(1).setProcessKey("p1").setStatus("1").setVersion("3").setCreateBy("10");
        ProcessDefinitionVersionDO targetVer = new ProcessDefinitionVersionDO()
                .setId(22L).setProcessDefinitionId(1).setVersion("2").setVersionNum(2);
        ProcessDefinitionVersionDO newDraftVer = new ProcessDefinitionVersionDO()
                .setId(33L).setProcessDefinitionId(1).setVersion(ProcessConstants.VERSION_DRAFT).setVersionNum(0);

        when(definitionMapper.selectById(1)).thenReturn(def);
        // 1: 查目标版本 "2"; 2: deleteVersionArtifacts 查旧 DRAFT (无); 3: info 查新 DRAFT
        when(versionMapper.selectOne(any())).thenReturn(targetVer, null, newDraftVer);
        when(contentMapper.selectById(22L)).thenReturn(new ProcessDefinitionContentDO()
                .setVersionId(22L).setProcessDefinitionId(1).setRawData(targetRaw));
        when(contentMapper.selectById(33L)).thenReturn(new ProcessDefinitionContentDO()
                .setVersionId(33L).setProcessDefinitionId(1).setRawData(targetRaw));
        doAnswer(inv -> {
            ProcessDefinitionVersionDO v = inv.getArgument(0);
            v.setId(33L);
            return 1;
        }).when(versionMapper).insert(any(ProcessDefinitionVersionDO.class));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "管理员"));

        service.rollback(new ProcessDefinitionRollbackDTO().setId(1).setVersion("2"));

        ArgumentCaptor<ProcessDefinitionDO> captor = ArgumentCaptor.forClass(ProcessDefinitionDO.class);
        verify(definitionMapper).updateById(captor.capture());
        assertEquals(ProcessConstants.DEF_STATUS_DRAFT, captor.getValue().getStatus());
        assertEquals(ProcessConstants.VERSION_DRAFT, captor.getValue().getVersion());

        ArgumentCaptor<ProcessDefinitionContentDO> contentCaptor = ArgumentCaptor.forClass(ProcessDefinitionContentDO.class);
        verify(contentMapper).insert(contentCaptor.capture());
        assertEquals(33L, contentCaptor.getValue().getVersionId());
        assertSame(targetRaw, contentCaptor.getValue().getRawData());
        assertNull(contentCaptor.getValue().getXml());
    }

    @Test
    @DisplayName("versionList：仅查轻量版本元数据表，不触碰内容大字段表，并回填元数据字段")
    void versionListQueriesOnlyLightweightVersionTable() {
        when(versionMapper.selectList(any())).thenReturn(List.of(
                new ProcessDefinitionVersionDO().setId(2L).setProcessDefinitionId(1).setVersion("10").setVersionNum(10)
                        .setFlowableDeploymentId("dep-10").setPublishRemark("大版本升级").setCreateBy("10"),
                new ProcessDefinitionVersionDO().setId(1L).setProcessDefinitionId(1).setVersion("2").setVersionNum(2)
                        .setFlowableDeploymentId("dep-2").setCreateBy("10")
        ));
        when(userNameHelper.resolveUserNames(any())).thenReturn(Map.of("10", "张三"));

        List<ProcessDefinitionVersionVO> versions = service.versionList(1);
        assertEquals(List.of("10", "2"), versions.stream().map(ProcessDefinitionVersionVO::getVersion).toList());
        assertEquals(10, versions.get(0).getVersionNum());
        assertEquals("dep-10", versions.get(0).getFlowableDeploymentId());
        assertEquals("大版本升级", versions.get(0).getPublishRemark());
        assertEquals("张三", versions.get(0).getCreateByName());
        verifyNoInteractions(contentMapper);
    }

    @Test
    @DisplayName("remove：曾发布过的草稿不允许删除")
    void removeRejectsPreviouslyPublishedDefinition() {
        when(definitionMapper.selectById(1)).thenReturn(new ProcessDefinitionDO()
                .setId(1).setStatus(ProcessConstants.DEF_STATUS_DRAFT).setVersion(ProcessConstants.VERSION_DRAFT));
        when(versionMapper.selectCount(any())).thenReturn(1L);

        assertThrows(BaseBusinessException.class, () -> service.remove(1));
        verify(definitionMapper, never()).deleteById(any(Integer.class));
        verifyNoInteractions(contentMapper);
    }

    @Test
    @DisplayName("deployList 与 startInfo：强制校验流程分类合法性与申请中心分类权限码（无权返回 403）")
    void deployListAndStartInfoEnforceCategoryPermission() {
        assertThrows(BaseBusinessException.class, () -> service.deployList(""));
        assertThrows(BaseBusinessException.class, () -> service.deployList("unknown"));

        when(permissionService.hasCode("process:application:oa")).thenReturn(false);
        BaseBusinessException forbiddenDeploy = assertThrows(BaseBusinessException.class,
                () -> service.deployList("oa"));
        assertEquals(403, forbiddenDeploy.getCode());

        when(guard.assertDefinitionPublished(1, null)).thenReturn(new ProcessDefinitionDO()
                .setId(1).setProcessKey("p1").setVersion("1").setProcessCategory("oa"));
        BaseBusinessException forbiddenStart = assertThrows(BaseBusinessException.class,
                () -> service.startInfo(1, null));
        assertEquals(403, forbiddenStart.getCode());

        when(permissionService.hasCode("process:application:default")).thenReturn(true);
        when(definitionMapper.selectList(any())).thenReturn(List.of());
        assertTrue(service.deployList("default").isEmpty());

        // startInfo 返回发起抄送配置，startCopyCandidates 校验分类权并懒加载候选人
        when(guard.assertDefinitionPublished(2, "1")).thenReturn(new ProcessDefinitionDO()
                .setId(2).setProcessKey("p2").setVersion("1").setProcessCategory("default"));
        StartEvent startEvent = new StartEvent();
        startEvent.setId("start1");
        ExtensionElement allowEl = new ExtensionElement();
        allowEl.setName("allowCopy");
        allowEl.setElementText("true");
        ExtensionElement scopeEl = new ExtensionElement();
        scopeEl.setName("copyScope");
        scopeEl.setElementText("specified");
        startEvent.addExtensionElement(allowEl);
        startEvent.addExtensionElement(scopeEl);
        when(flowableFacade.getStartEvent("p2", "1")).thenReturn(startEvent);
        when(flowableFacade.findStartNextUserTaskInfos("p2", "1")).thenReturn(List.of());

        ProcessStartInfoVO startInfo = service.startInfo(2, "1");
        assertEquals(Boolean.TRUE, startInfo.getAllowCopy());
        assertEquals("specified", startInfo.getCopyScope());

        when(scopeResolver.listStartCopyCandidates(any(), eq("10")))
                .thenReturn(List.of(new UserSelectorVO().setId(15).setNickname("王五")));
        List<UserSelectorVO> startCands = service.startCopyCandidates(2, "1");
        assertEquals(1, startCands.size());
        assertEquals(15, startCands.get(0).getId());
    }

    @Test
    @DisplayName("previewCandidatePool：拦截非法结构（空组/禁用组/非正整数），合法规则含 0 人交集正常返回")
    void previewCandidatePoolValidatesStructureAndDelegatesToResolver() {
        assertThrows(BaseBusinessException.class, () -> service.previewCandidatePool(null));
        assertThrows(BaseBusinessException.class, () -> service.previewCandidatePool(
                new CandidatePoolPreviewDTO().setGroups(List.of())));
        assertThrows(BaseBusinessException.class, () -> service.previewCandidatePool(
                new CandidatePoolPreviewDTO().setGroups(List.of(
                        new CandidatePoolPreviewDTO.RuleGroupDTO().setRules(List.of(
                                new CandidatePoolPreviewDTO.RuleItemDTO().setType("dept").setIds(List.of(-1))))))));

        CandidatePoolPreviewDTO validDto = new CandidatePoolPreviewDTO()
                .setGroups(List.of(new CandidatePoolPreviewDTO.RuleGroupDTO().setRules(List.of(
                        new CandidatePoolPreviewDTO.RuleItemDTO().setType("dept").setIds(List.of(10)).setIncludeSubDept(true),
                        new CandidatePoolPreviewDTO.RuleItemDTO().setType("role").setIds(List.of(3))
                ))));
        CandidatePoolPreviewVO expected = new CandidatePoolPreviewVO(0, List.of(0), 0, false, List.of());
        when(candidateResolver.previewPool(any(CandidatePoolRule.class))).thenReturn(expected);

        CandidatePoolPreviewVO actual = service.previewCandidatePool(validDto);
        assertSame(expected, actual);
        assertEquals(0, actual.getTotal());
    }

}

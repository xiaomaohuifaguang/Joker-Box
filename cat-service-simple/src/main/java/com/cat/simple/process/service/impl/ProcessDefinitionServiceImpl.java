package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.approval.ApprovalContext;
import com.cat.simple.process.engine.approval.CandidatePoolRule;
import com.cat.simple.process.engine.approval.CandidateResolver;
import com.cat.simple.process.engine.approval.TaskAssigneeScopeResolver;
import com.cat.simple.process.engine.bpmn.BpmnBuildResult;
import com.cat.simple.process.engine.bpmn.ProcessDefinitionValidator;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.exception.ProcessValidationException;
import com.cat.simple.process.mapper.ProcessDefinitionContentMapper;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessDefinitionVersionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.dto.CandidatePoolPreviewDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionFormBindingDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionUpdateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionValidateDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionContentDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessDefinitionVersionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionNodeDO;
import com.cat.simple.process.model.vo.CandidatePoolPreviewVO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import com.cat.simple.process.model.vo.ProcessValidationResultVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.process.service.ProcessFormService;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.PermissionService;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RepositoryService;
import org.flowable.engine.repository.Deployment;
import org.flowable.engine.repository.ProcessDefinition;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 流程定义管理服务实现
 * <p>
 * 版本元数据（{@code cat_process_definition_version}）与大字段内容（{@code cat_process_definition_content}）
 * 垂直分离、1:1 共享主键 {@code version_id}；列表、版本历史与可删除判断均仅查轻量版本元数据表。
 * </p>
 */
@Service
@RequiredArgsConstructor
public class ProcessDefinitionServiceImpl implements ProcessDefinitionService {

    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int DRAFT_VERSION_NUM = 0;

    private final ProcessDefinitionMapper definitionMapper;
    private final ProcessDefinitionVersionMapper versionMapper;
    private final ProcessDefinitionContentMapper contentMapper;
    private final ProcessDefinitionFormMapper definitionFormMapper;
    private final ProcessNodeFieldPermissionMapper fieldPermissionMapper;
    private final ProcessGatewayConditionMapper gatewayConditionMapper;
    private final ProcessGatewayConditionNodeMapper gatewayConditionNodeMapper;
    private final ObjectProvider<RepositoryService> repositoryServiceProvider;
    private final FlowableFacade flowableFacade;
    private final ProcessDefinitionValidator processDefinitionValidator;
    private final GatewayConditionEngine gatewayConditionEngine;
    private final ProcessFormService processFormService;
    private final ProcessGuard guard;
    private final CandidateResolver candidateResolver;
    private final TaskAssigneeScopeResolver scopeResolver;
    private final ProcessUserNameHelper userNameHelper;
    private final PermissionService permissionService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO add(ProcessDefinitionCreateDTO dto) {
        validateCategory(dto.getProcessCategory());
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        String processKey = generateProcessKey();
        ProcessDefinitionFormDO globalForm = toGlobalFormDO(dto.getGlobalFormBinding());

        // 保存草稿采用松规则：不强制校验拓扑与网关条件，允许暂存半成品画布
        BpmnBuildResult buildResult = flowableFacade.buildBpmn(
                processKey, dto.getProcessName(), dto.getProcessDescription(), dto.getRawData(), globalForm);

        LocalDateTime now = LocalDateTime.now();
        ProcessDefinitionDO entity = new ProcessDefinitionDO()
                .setProcessKey(processKey)
                .setProcessCategory(dto.getProcessCategory())
                .setProcessName(dto.getProcessName())
                .setProcessDescription(dto.getProcessDescription())
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setStatus(ProcessConstants.DEF_STATUS_DRAFT)
                .setCreateBy(currentUserId)
                .setCreateTime(now)
                .setUpdateTime(now);
        definitionMapper.insert(entity);

        ProcessDefinitionVersionDO draftVersion = new ProcessDefinitionVersionDO()
                .setProcessDefinitionId(entity.getId())
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setVersionNum(DRAFT_VERSION_NUM)
                .setCreateBy(currentUserId)
                .setCreateTime(now)
                .setUpdateTime(now);
        versionMapper.insert(draftVersion);

        contentMapper.insert(new ProcessDefinitionContentDO()
                .setVersionId(draftVersion.getId())
                .setProcessDefinitionId(entity.getId())
                .setRawData(dto.getRawData())
                .setUpdateTime(now));

        processFormService.saveDraftBindings(
                entity.getId(),
                globalForm,
                buildResult.nodeFormBindings(),
                buildResult.nodeFieldPermissions(),
                currentUserId);
        replaceGatewayConditions(entity.getId(), ProcessConstants.VERSION_DRAFT, buildResult.gatewayConditions(), currentUserId);

        return info(entity.getId(), ProcessConstants.VERSION_DRAFT);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO save(ProcessDefinitionUpdateDTO dto) {
        validateCategory(dto.getProcessCategory());
        ProcessDefinitionDO existing = definitionMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BaseBusinessException("流程定义不存在: " + dto.getId());
        }
        if (ProcessConstants.DEF_STATUS_PUBLISHED.equals(existing.getStatus())) {
            throw new BaseBusinessException("已发布的流程定义不允许直接编辑，请先停用后再修改");
        }

        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        ProcessDefinitionFormDO globalForm = toGlobalFormDO(dto.getGlobalFormBinding());
        // 保存草稿采用松规则：不强制校验拓扑与网关条件，允许暂存半成品画布
        BpmnBuildResult buildResult = flowableFacade.buildBpmn(
                existing.getProcessKey(), dto.getProcessName(), dto.getProcessDescription(), dto.getRawData(), globalForm);

        LocalDateTime now = LocalDateTime.now();
        existing.setProcessName(dto.getProcessName())
                .setProcessCategory(dto.getProcessCategory())
                .setProcessDescription(dto.getProcessDescription())
                .setUpdateTime(now);
        definitionMapper.updateById(existing);

        ProcessDefinitionVersionDO draftVersion = selectVersion(existing.getId(), ProcessConstants.VERSION_DRAFT);
        if (draftVersion == null) {
            draftVersion = new ProcessDefinitionVersionDO()
                    .setProcessDefinitionId(existing.getId())
                    .setVersion(ProcessConstants.VERSION_DRAFT)
                    .setVersionNum(DRAFT_VERSION_NUM)
                    .setCreateBy(currentUserId)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            versionMapper.insert(draftVersion);
            contentMapper.insert(new ProcessDefinitionContentDO()
                    .setVersionId(draftVersion.getId())
                    .setProcessDefinitionId(existing.getId())
                    .setRawData(dto.getRawData())
                    .setUpdateTime(now));
        } else {
            draftVersion.setUpdateTime(now);
            versionMapper.updateById(draftVersion);
            ProcessDefinitionContentDO content = contentMapper.selectById(draftVersion.getId());
            if (content == null) {
                contentMapper.insert(new ProcessDefinitionContentDO()
                        .setVersionId(draftVersion.getId())
                        .setProcessDefinitionId(existing.getId())
                        .setRawData(dto.getRawData())
                        .setUpdateTime(now));
            } else {
                content.setRawData(dto.getRawData()).setUpdateTime(now);
                contentMapper.updateById(content);
            }
        }

        processFormService.saveDraftBindings(
                existing.getId(),
                globalForm,
                buildResult.nodeFormBindings(),
                buildResult.nodeFieldPermissions(),
                currentUserId);
        replaceGatewayConditions(existing.getId(), ProcessConstants.VERSION_DRAFT, buildResult.gatewayConditions(), currentUserId);

        return info(existing.getId(), ProcessConstants.VERSION_DRAFT);
    }

    @Override
    public ProcessValidationResultVO validate(ProcessDefinitionValidateDTO dto) {
        ProcessDefinitionValidateDTO param = dto == null ? new ProcessDefinitionValidateDTO() : dto;
        return processDefinitionValidator.validate(
                null,
                param.getProcessName(),
                param.getProcessCategory(),
                param.getProcessDescription(),
                param.getRawData(),
                toGlobalFormDO(param.getGlobalFormBinding())
        ).result();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO deploy(Integer id, String publishRemark) {
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        if (!ProcessConstants.DEF_STATUS_DRAFT.equals(definition.getStatus())
                && !ProcessConstants.DEF_STATUS_STOPPED.equals(definition.getStatus())) {
            throw new BaseBusinessException("仅草稿或已停用状态的流程定义允许发布");
        }
        ProcessDefinitionVersionDO draftVersion = selectVersion(id, ProcessConstants.VERSION_DRAFT);
        ProcessDefinitionContentDO draftContent = draftVersion == null ? null : contentMapper.selectById(draftVersion.getId());
        if (draftContent == null || draftContent.getRawData() == null) {
            throw new BaseBusinessException("草稿版本画布数据不存在，无法发布");
        }

        ProcessDefinitionFormDO globalForm = definitionFormMapper.selectOne(
                Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                        .eq(ProcessDefinitionFormDO::getProcessDefinitionId, id)
                        .eq(ProcessDefinitionFormDO::getVersion, ProcessConstants.VERSION_DRAFT)
                        .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_GLOBAL)
                        .last("LIMIT 1"));

        // 1. 与 /validate 同源执行发布全量强校验，未通过则抛出结构化校验异常（HTTP 400）
        ProcessDefinitionValidator.ValidationOutcome outcome = processDefinitionValidator.validate(
                definition.getProcessKey(),
                definition.getProcessName(),
                definition.getProcessCategory(),
                definition.getProcessDescription(),
                draftContent.getRawData(),
                globalForm);
        if (!outcome.result().isValid()) {
            throw new ProcessValidationException(outcome.result().getErrors(), outcome.result().getWarnings());
        }
        BpmnBuildResult buildResult = outcome.buildResult();
        processFormService.validateFormBindingsForDeploy(id, ProcessConstants.VERSION_DRAFT);

        // 2. 部署到 Flowable 引擎并取得新版本号与引擎侧 ID
        RepositoryService repositoryService = requireRepositoryService();
        Deployment deployment = repositoryService.createDeployment()
                .addBpmnModel("cat/process/" + definition.getProcessKey() + ".bpmn20.xml", buildResult.bpmnModel())
                .name(definition.getProcessName())
                .category(definition.getProcessCategory())
                .key(definition.getProcessKey())
                .deploy();

        ProcessDefinition deployed = repositoryService.createProcessDefinitionQuery()
                .processDefinitionKey(definition.getProcessKey())
                .latestVersion()
                .singleResult();
        if (deployed == null) {
            throw new BaseBusinessException("Flowable 流程部署失败，未查询到新发布版本");
        }
        int newVersionNum = deployed.getVersion();
        String newVersion = String.valueOf(newVersionNum);
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        LocalDateTime now = LocalDateTime.now();

        // 3. 写入正式发布版本元数据与大字段内容（1:1 共享主键），复制子表配置并清理 DRAFT
        ProcessDefinitionVersionDO publishedVersion = new ProcessDefinitionVersionDO()
                .setProcessDefinitionId(id)
                .setVersion(newVersion)
                .setVersionNum(newVersionNum)
                .setFlowableDeploymentId(deployment.getId())
                .setFlowableProcDefId(deployed.getId())
                .setPublishRemark(StringUtils.hasText(publishRemark) ? publishRemark.trim() : null)
                .setCreateBy(currentUserId)
                .setCreateTime(now)
                .setUpdateTime(now);
        versionMapper.insert(publishedVersion);

        contentMapper.insert(new ProcessDefinitionContentDO()
                .setVersionId(publishedVersion.getId())
                .setProcessDefinitionId(id)
                .setRawData(draftContent.getRawData())
                .setXml(buildResult.xmlStr().getBytes(StandardCharsets.UTF_8))
                .setUpdateTime(now));

        copySubArtifacts(id, ProcessConstants.VERSION_DRAFT, newVersion, currentUserId);
        deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);

        definition.setStatus(ProcessConstants.DEF_STATUS_PUBLISHED)
                .setVersion(newVersion)
                .setUpdateTime(now);
        definitionMapper.updateById(definition);

        return info(id, newVersion);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(Integer id) {
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        if (!isDeletable(definition)) {
            throw new BaseBusinessException("已发布、已停用或曾经发布过的流程定义不允许删除");
        }
        deleteAllVersionArtifacts(id);
        definitionMapper.deleteById(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void stop(Integer id) {
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        if (!ProcessConstants.DEF_STATUS_PUBLISHED.equals(definition.getStatus())) {
            throw new BaseBusinessException("仅已发布的流程定义支持停用");
        }
        String latestVersion = definition.getVersion();
        String currentUserId = String.valueOf(SecurityUtils.getUserId());

        if (StringUtils.hasText(latestVersion) && !ProcessConstants.VERSION_DRAFT.equals(latestVersion)) {
            ProcessDefinitionVersionDO source = selectVersion(id, latestVersion);
            if (source != null) {
                copyVersionToDraft(id, source, currentUserId);
            } else {
                deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);
            }
        } else {
            deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);
        }

        definition.setStatus(ProcessConstants.DEF_STATUS_STOPPED)
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setUpdateTime(LocalDateTime.now());
        definitionMapper.updateById(definition);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO rollback(ProcessDefinitionRollbackDTO dto) {
        Integer id = dto.getId();
        String targetVersion = dto.getVersion();
        if (ProcessConstants.VERSION_DRAFT.equals(targetVersion)) {
            throw new BaseBusinessException("回滚目标版本不能为 DRAFT");
        }
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        ProcessDefinitionVersionDO targetVer = selectVersion(id, targetVersion);
        if (targetVer == null) {
            throw new BaseBusinessException("指定的历史版本不存在: " + targetVersion);
        }

        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        copyVersionToDraft(id, targetVer, currentUserId);

        definition.setStatus(ProcessConstants.DEF_STATUS_DRAFT)
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setUpdateTime(LocalDateTime.now());
        definitionMapper.updateById(definition);

        return info(id, ProcessConstants.VERSION_DRAFT);
    }

    @Override
    public ProcessDefinitionDetailVO info(Integer id, String version) {
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        String queryVersion;
        if (StringUtils.hasText(version)) {
            queryVersion = version;
        } else if (ProcessConstants.DEF_STATUS_PUBLISHED.equals(definition.getStatus())
                && StringUtils.hasText(definition.getVersion())) {
            queryVersion = definition.getVersion();
        } else {
            queryVersion = ProcessConstants.VERSION_DRAFT;
        }

        ProcessDefinitionVersionDO versionDO = selectVersion(id, queryVersion);
        if (StringUtils.hasText(version) && versionDO == null) {
            throw new BaseBusinessException("指定版本的流程快照不存在: " + version);
        }

        ProcessDefinitionDetailVO vo = ProcessConvert.INSTANCE.toDefinitionDetailVO(definition);
        vo.setVersion(queryVersion);
        vo.setDeletable(isDeletable(definition));
        if (versionDO != null) {
            ProcessDefinitionContentDO content = contentMapper.selectById(versionDO.getId());
            if (content != null) {
                vo.setRawData(content.getRawData());
                if (content.getXml() != null && content.getXml().length > 0) {
                    vo.setXmlStr(new String(content.getXml(), StandardCharsets.UTF_8));
                }
            }
        }
        vo.setGlobalFormBinding(processFormService.getGlobalFormBinding(id, queryVersion));
        vo.setNodeFormBindings(processFormService.listNodeFormBindings(id, queryVersion));
        vo.setNodeFieldPermissions(processFormService.listNodeFieldPermissions(id, queryVersion));
        vo.setGatewayConditions(loadGatewayConditionVOs(id, queryVersion));

        Map<String, String> nameMap = userNameHelper.resolveUserNames(List.of(
                definition.getCreateBy() == null ? "" : definition.getCreateBy()));
        vo.setCreateByName(nameMap.getOrDefault(definition.getCreateBy(), definition.getCreateBy()));
        return vo;
    }

    @Override
    public PageResult<ProcessDefinitionVO> queryPage(ProcessDefinitionQueryDTO query) {
        ProcessDefinitionQueryDTO param = query == null ? new ProcessDefinitionQueryDTO() : query;
        IPage<ProcessDefinitionDO> mpPage = definitionMapper.selectDefinitionPage(PageUtils.toPage(param), param);
        List<ProcessDefinitionVO> voList = ProcessConvert.INSTANCE.toDefinitionVOList(mpPage.getRecords());
        enrichDefinitionSummaries(voList);
        return PageResult.of(voList, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    @Override
    public List<ProcessDefinitionVO> deployList(String processCategory) {
        ProcessCategoryEnum category = requireApplicationCategoryAccess(processCategory);
        List<ProcessDefinitionDO> list = definitionMapper.selectList(
                Wrappers.<ProcessDefinitionDO>lambdaQuery()
                        .eq(ProcessDefinitionDO::getStatus, ProcessConstants.DEF_STATUS_PUBLISHED)
                        .eq(ProcessDefinitionDO::getProcessCategory, category.getCode())
                        .orderByDesc(ProcessDefinitionDO::getUpdateTime, ProcessDefinitionDO::getId));
        List<ProcessDefinitionVO> voList = ProcessConvert.INSTANCE.toDefinitionVOList(list);
        enrichDefinitionSummaries(voList);
        return voList;
    }

    @Override
    public List<ProcessDefinitionVersionVO> versionList(Integer id) {
        // 直接走 cat_process_definition_version 索引倒序查询，100% 不触碰大字段表
        List<ProcessDefinitionVersionDO> list = versionMapper.selectList(
                Wrappers.<ProcessDefinitionVersionDO>lambdaQuery()
                        .eq(ProcessDefinitionVersionDO::getProcessDefinitionId, id)
                        .gt(ProcessDefinitionVersionDO::getVersionNum, DRAFT_VERSION_NUM)
                        .orderByDesc(ProcessDefinitionVersionDO::getVersionNum));

        List<ProcessDefinitionVersionVO> voList = ProcessConvert.INSTANCE.toVersionVOList(list);
        List<String> creatorIds = voList.stream().map(ProcessDefinitionVersionVO::getCreateBy).toList();
        Map<String, String> nameMap = userNameHelper.resolveUserNames(creatorIds);
        for (ProcessDefinitionVersionVO vo : voList) {
            vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
        }
        return voList;
    }

    @Override
    public ProcessStartInfoVO startInfo(Integer id, String version) {
        ProcessDefinitionDO definition = guard.assertDefinitionPublished(id, version);
        requireApplicationCategoryAccess(definition.getProcessCategory());
        StartEvent startEvent = flowableFacade.getStartEvent(definition.getProcessKey(), definition.getVersion());

        ApprovalContext.StartCopyConfig startCopy = ApprovalContext.StartCopyConfig.from(startEvent);
        ProcessStartInfoVO vo = ProcessConvert.INSTANCE.toStartInfoVO(definition);
        vo.setStartForm(processFormService.renderStartForm(definition.getId(), definition.getVersion(), startEvent.getId()));
        vo.setNextUserTaskInfos(flowableFacade.findStartNextUserTaskInfos(definition.getProcessKey(), definition.getVersion()));
        vo.setAllowCopy(startCopy.allowCopy());
        if (startCopy.allowCopy()) {
            vo.setCopyScope(startCopy.scopeConfig().resolvedScope().getCode());
        }
        return vo;
    }

    @Override
    public List<UserSelectorVO> startCopyCandidates(Integer id, String version) {
        ProcessDefinitionDO definition = guard.assertDefinitionPublished(id, version);
        requireApplicationCategoryAccess(definition.getProcessCategory());
        StartEvent startEvent = flowableFacade.getStartEvent(definition.getProcessKey(), definition.getVersion());
        return scopeResolver.listStartCopyCandidates(
                ApprovalContext.StartCopyConfig.from(startEvent), String.valueOf(SecurityUtils.getUserId()));
    }

    @Override
    public List<SelectOption> delegateExpressions() {
        return ProcessConstants.DELEGATE_EXPRESSION_OPTIONS;
    }

    @Override
    public CandidatePoolPreviewVO previewCandidatePool(CandidatePoolPreviewDTO dto) {
        if (dto == null) {
            throw new BaseBusinessException("选人策略组配置不能为空");
        }
        CandidatePoolRule rule = dto.toRule();
        List<String> errors = rule.validateStructure("");
        if (!errors.isEmpty()) {
            throw new BaseBusinessException(errors.get(0));
        }
        return candidateResolver.previewPool(rule);
    }

    /* ========== 私有收敛辅助方法 ========== */

    /**
     * 将指定历史版本（元数据 + 画布 + 子表）复制为全新 DRAFT 草稿
     */
    private void copyVersionToDraft(Integer defId, ProcessDefinitionVersionDO sourceVersion, String userId) {
        ProcessDefinitionContentDO sourceContent = contentMapper.selectById(sourceVersion.getId());
        deleteVersionArtifacts(defId, ProcessConstants.VERSION_DRAFT);

        LocalDateTime now = LocalDateTime.now();
        ProcessDefinitionVersionDO draftVersion = new ProcessDefinitionVersionDO()
                .setProcessDefinitionId(defId)
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setVersionNum(DRAFT_VERSION_NUM)
                .setCreateBy(userId)
                .setCreateTime(now)
                .setUpdateTime(now);
        versionMapper.insert(draftVersion);

        contentMapper.insert(new ProcessDefinitionContentDO()
                .setVersionId(draftVersion.getId())
                .setProcessDefinitionId(defId)
                .setRawData(sourceContent == null ? null : sourceContent.getRawData())
                .setXml(null)
                .setUpdateTime(now));

        copySubArtifacts(defId, sourceVersion.getVersion(), ProcessConstants.VERSION_DRAFT, userId);
    }

    private void copySubArtifacts(Integer defId, String sourceVersion, String targetVersion, String userId) {
        definitionFormMapper.copyVersion(defId, sourceVersion, targetVersion);
        fieldPermissionMapper.copyVersion(defId, sourceVersion, targetVersion);
        List<ProcessGatewayConditionVO> sourceConditions = loadGatewayConditionVOs(defId, sourceVersion);
        replaceGatewayConditions(defId, targetVersion, sourceConditions, userId);
    }

    private void deleteVersionArtifacts(Integer defId, String version) {
        ProcessDefinitionVersionDO versionDO = selectVersion(defId, version);
        if (versionDO != null) {
            contentMapper.deleteById(versionDO.getId());
            versionMapper.deleteById(versionDO.getId());
        }
        definitionFormMapper.deleteByDefAndVersion(defId, version);
        fieldPermissionMapper.deleteByDefAndVersion(defId, version);
        deleteGatewayConditions(defId, version);
    }

    private void deleteAllVersionArtifacts(Integer defId) {
        contentMapper.deleteAllByDef(defId);
        versionMapper.deleteAllByDef(defId);
        definitionFormMapper.deleteAllByDef(defId);
        fieldPermissionMapper.deleteAllByDef(defId);
        deleteGatewayConditions(defId, null);
    }

    private List<ProcessGatewayConditionVO> loadGatewayConditionVOs(Integer defId, String version) {
        List<ProcessGatewayConditionDO> conditions = gatewayConditionMapper.selectList(
                Wrappers.<ProcessGatewayConditionDO>lambdaQuery()
                        .eq(ProcessGatewayConditionDO::getProcessDefinitionId, defId)
                        .eq(ProcessGatewayConditionDO::getVersion, version));
        if (CollectionUtils.isEmpty(conditions)) {
            return List.of();
        }
        List<ProcessGatewayConditionVO> result = new ArrayList<>(conditions.size());
        for (ProcessGatewayConditionDO entity : conditions) {
            ProcessGatewayConditionVO vo = ProcessConvert.INSTANCE.toGatewayConditionVO(entity);
            if (ProcessConstants.CONDITION_TYPE_CUSTOM.equals(entity.getConditionType())) {
                vo.setRuleTree(gatewayConditionEngine.loadRuleTree(entity.getId()));
            }
            result.add(vo);
        }
        return result;
    }

    private void replaceGatewayConditions(Integer defId,
                                          String version,
                                          List<ProcessGatewayConditionVO> conditions,
                                          String userId) {
        deleteGatewayConditions(defId, version);
        if (CollectionUtils.isEmpty(conditions)) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (ProcessGatewayConditionVO condition : conditions) {
            if (condition == null
                    || !StringUtils.hasText(condition.getSequenceFlowId())
                    || !StringUtils.hasText(condition.getSourceNodeId())
                    || !StringUtils.hasText(condition.getTargetNodeId())) {
                continue;
            }
            boolean isDefault = Boolean.TRUE.equals(condition.getIsDefault());
            String conditionType = condition.getConditionType();
            if (!isDefault && !StringUtils.hasText(conditionType)) {
                continue;
            }
            ProcessGatewayConditionDO entity = new ProcessGatewayConditionDO()
                    .setProcessDefinitionId(defId)
                    .setVersion(version)
                    .setSequenceFlowId(condition.getSequenceFlowId())
                    .setSourceNodeId(condition.getSourceNodeId())
                    .setTargetNodeId(condition.getTargetNodeId())
                    .setConditionType(conditionType)
                    .setIsDefault(isDefault)
                    .setNativeExpression(condition.getNativeExpression())
                    .setCreateBy(userId)
                    .setCreateTime(now);
            gatewayConditionMapper.insert(entity);

            if (ProcessConstants.CONDITION_TYPE_CUSTOM.equals(entity.getConditionType())
                    && !CollectionUtils.isEmpty(condition.getRuleTree())) {
                int sort = 0;
                for (ProcessGatewayConditionNodeVO root : condition.getRuleTree()) {
                    insertConditionNodeRecursive(root, null, entity.getId(), sort++);
                }
            }
        }
    }

    private void insertConditionNodeRecursive(ProcessGatewayConditionNodeVO node,
                                              Long parentId,
                                              Long conditionId,
                                              int fallbackSort) {
        if (node == null || !StringUtils.hasText(node.getNodeType())) {
            return;
        }
        ProcessGatewayConditionNodeDO entity = new ProcessGatewayConditionNodeDO()
                .setConditionId(conditionId)
                .setParentId(parentId)
                .setNodeType(node.getNodeType())
                .setCategory(node.getCategory())
                .setFieldKey(node.getFieldKey())
                .setOperator(node.getOperator())
                .setValue(node.getValue())
                .setSort(node.getSort() != null ? node.getSort() : fallbackSort);
        gatewayConditionNodeMapper.insert(entity);

        if (!CollectionUtils.isEmpty(node.getChildren())) {
            int childSort = 0;
            for (ProcessGatewayConditionNodeVO child : node.getChildren()) {
                insertConditionNodeRecursive(child, entity.getId(), conditionId, childSort++);
            }
        }
    }

    private void deleteGatewayConditions(Integer defId, String version) {
        List<ProcessGatewayConditionDO> existing = gatewayConditionMapper.selectList(
                Wrappers.<ProcessGatewayConditionDO>lambdaQuery()
                        .select(ProcessGatewayConditionDO::getId)
                        .eq(ProcessGatewayConditionDO::getProcessDefinitionId, defId)
                        .eq(StringUtils.hasText(version), ProcessGatewayConditionDO::getVersion, version));
        if (!CollectionUtils.isEmpty(existing)) {
            List<Long> conditionIds = existing.stream().map(ProcessGatewayConditionDO::getId).toList();
            gatewayConditionNodeMapper.delete(Wrappers.<ProcessGatewayConditionNodeDO>lambdaQuery()
                    .in(ProcessGatewayConditionNodeDO::getConditionId, conditionIds));
        }
        if (StringUtils.hasText(version)) {
            gatewayConditionMapper.deleteByDefAndVersion(defId, version);
        } else {
            gatewayConditionMapper.deleteAllByDef(defId);
        }
    }

    private boolean isDeletable(ProcessDefinitionDO definition) {
        if (definition == null || !ProcessConstants.DEF_STATUS_DRAFT.equals(definition.getStatus())) {
            return false;
        }
        long publishedCount = versionMapper.selectCount(Wrappers.<ProcessDefinitionVersionDO>lambdaQuery()
                .eq(ProcessDefinitionVersionDO::getProcessDefinitionId, definition.getId())
                .gt(ProcessDefinitionVersionDO::getVersionNum, DRAFT_VERSION_NUM));
        return publishedCount == 0;
    }

    private void enrichDefinitionSummaries(List<ProcessDefinitionVO> voList) {
        if (CollectionUtils.isEmpty(voList)) {
            return;
        }
        List<String> creatorIds = voList.stream().map(ProcessDefinitionVO::getCreateBy).toList();
        Map<String, String> nameMap = userNameHelper.resolveUserNames(creatorIds);

        List<Integer> draftDefIds = voList.stream()
                .filter(v -> ProcessConstants.DEF_STATUS_DRAFT.equals(v.getStatus()))
                .map(ProcessDefinitionVO::getId)
                .filter(Objects::nonNull)
                .toList();
        Set<Integer> everPublishedDefIds = new HashSet<>();
        if (!draftDefIds.isEmpty()) {
            versionMapper.selectList(Wrappers.<ProcessDefinitionVersionDO>lambdaQuery()
                            .select(ProcessDefinitionVersionDO::getProcessDefinitionId)
                            .in(ProcessDefinitionVersionDO::getProcessDefinitionId, draftDefIds)
                            .gt(ProcessDefinitionVersionDO::getVersionNum, DRAFT_VERSION_NUM))
                    .forEach(item -> everPublishedDefIds.add(item.getProcessDefinitionId()));
        }
        for (ProcessDefinitionVO vo : voList) {
            vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
            boolean canDelete = ProcessConstants.DEF_STATUS_DRAFT.equals(vo.getStatus())
                    && !everPublishedDefIds.contains(vo.getId());
            vo.setDeletable(canDelete);
        }
    }

    private ProcessDefinitionVersionDO selectVersion(Integer defId, String version) {
        return versionMapper.selectOne(Wrappers.<ProcessDefinitionVersionDO>lambdaQuery()
                .eq(ProcessDefinitionVersionDO::getProcessDefinitionId, defId)
                .eq(ProcessDefinitionVersionDO::getVersion, version)
                .last("LIMIT 1"));
    }

    private ProcessDefinitionFormDO toGlobalFormDO(ProcessDefinitionFormBindingDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getFormId())) {
            return null;
        }
        return new ProcessDefinitionFormDO()
                .setFormId(dto.getFormId())
                .setFormVersion(dto.getFormVersion())
                .setBindType(ProcessConstants.BIND_TYPE_GLOBAL);
    }

    private void validateCategory(String category) {
        ProcessCategoryEnum.require(category);
    }

    private ProcessCategoryEnum requireApplicationCategoryAccess(String rawCategory) {
        ProcessCategoryEnum category = ProcessCategoryEnum.require(rawCategory);
        if (!permissionService.hasCode(category.applicationPermissionCode())) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, "无权访问该流程分类: " + category.getName());
        }
        return category;
    }

    private String generateProcessKey() {
        StringBuilder sb = new StringBuilder(ProcessConstants.PROCESS_KEY_PREFIX);
        for (int i = 0; i < 10; i++) {
            sb.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        return sb.toString();
    }

    private RepositoryService requireRepositoryService() {
        RepositoryService service = repositoryServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 流程引擎未启用");
        }
        return service;
    }

}

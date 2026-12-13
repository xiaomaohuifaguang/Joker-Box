package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.engine.FlowableFacade;
import com.cat.simple.process.engine.bpmn.BpmnBuildResult;
import com.cat.simple.process.engine.gateway.GatewayConditionEngine;
import com.cat.simple.process.engine.gateway.GatewayConditionValidator;
import com.cat.simple.process.engine.guard.ProcessGuard;
import com.cat.simple.process.enums.ProcessCategoryEnum;
import com.cat.simple.process.mapper.ProcessDefinitionBytearrayMapper;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessDefinitionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionMapper;
import com.cat.simple.process.mapper.ProcessGatewayConditionNodeMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.dto.ProcessDefinitionCreateDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionFormBindingDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionQueryDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionRollbackDTO;
import com.cat.simple.process.model.dto.ProcessDefinitionUpdateDTO;
import com.cat.simple.process.model.entity.ProcessDefinitionBytearrayDO;
import com.cat.simple.process.model.entity.ProcessDefinitionDO;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionDO;
import com.cat.simple.process.model.entity.ProcessGatewayConditionNodeDO;
import com.cat.simple.process.model.vo.ProcessDefinitionDetailVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVO;
import com.cat.simple.process.model.vo.ProcessDefinitionVersionVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionNodeVO;
import com.cat.simple.process.model.vo.ProcessGatewayConditionVO;
import com.cat.simple.process.model.vo.ProcessStartInfoVO;
import com.cat.simple.process.service.ProcessDefinitionService;
import com.cat.simple.process.service.ProcessFormService;
import lombok.RequiredArgsConstructor;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.engine.RepositoryService;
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
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 流程定义管理服务实现
 */
@Service
@RequiredArgsConstructor
public class ProcessDefinitionServiceImpl implements ProcessDefinitionService {

    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final ProcessDefinitionMapper definitionMapper;
    private final ProcessDefinitionBytearrayMapper bytearrayMapper;
    private final ProcessDefinitionFormMapper definitionFormMapper;
    private final ProcessNodeFieldPermissionMapper fieldPermissionMapper;
    private final ProcessGatewayConditionMapper gatewayConditionMapper;
    private final ProcessGatewayConditionNodeMapper gatewayConditionNodeMapper;
    private final ObjectProvider<RepositoryService> repositoryServiceProvider;
    private final FlowableFacade flowableFacade;
    private final GatewayConditionValidator gatewayConditionValidator;
    private final GatewayConditionEngine gatewayConditionEngine;
    private final ProcessFormService processFormService;
    private final ProcessGuard guard;
    private final ProcessUserNameHelper userNameHelper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO add(ProcessDefinitionCreateDTO dto) {
        validateCategory(dto.getProcessCategory());
        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        String processKey = generateProcessKey();
        ProcessDefinitionFormDO globalForm = toGlobalFormDO(dto.getGlobalFormBinding());

        BpmnBuildResult buildResult = flowableFacade.buildBpmn(
                processKey, dto.getProcessName(), dto.getProcessDescription(), dto.getRawData(), globalForm);
        gatewayConditionValidator.validate(buildResult.gatewayConditions());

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

        bytearrayMapper.insert(new ProcessDefinitionBytearrayDO()
                .setProcessDefinitionId(entity.getId())
                .setVersion(ProcessConstants.VERSION_DRAFT)
                .setRawData(dto.getRawData())
                .setCreateBy(currentUserId)
                .setCreateTime(now));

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
        BpmnBuildResult buildResult = flowableFacade.buildBpmn(
                existing.getProcessKey(), dto.getProcessName(), dto.getProcessDescription(), dto.getRawData(), globalForm);
        gatewayConditionValidator.validate(buildResult.gatewayConditions());

        LocalDateTime now = LocalDateTime.now();
        existing.setProcessName(dto.getProcessName())
                .setProcessCategory(dto.getProcessCategory())
                .setProcessDescription(dto.getProcessDescription())
                .setUpdateTime(now);
        definitionMapper.updateById(existing);

        ProcessDefinitionBytearrayDO draft = selectBytearray(existing.getId(), ProcessConstants.VERSION_DRAFT);
        if (draft == null) {
            bytearrayMapper.insert(new ProcessDefinitionBytearrayDO()
                    .setProcessDefinitionId(existing.getId())
                    .setVersion(ProcessConstants.VERSION_DRAFT)
                    .setRawData(dto.getRawData())
                    .setCreateBy(currentUserId)
                    .setCreateTime(now));
        } else {
            draft.setRawData(dto.getRawData());
            bytearrayMapper.updateById(draft);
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
    @Transactional(rollbackFor = Exception.class)
    public ProcessDefinitionDetailVO deploy(Integer id) {
        ProcessDefinitionDO definition = definitionMapper.selectById(id);
        if (definition == null) {
            throw new BaseBusinessException("流程定义不存在: " + id);
        }
        if (!ProcessConstants.DEF_STATUS_DRAFT.equals(definition.getStatus())
                && !ProcessConstants.DEF_STATUS_STOPPED.equals(definition.getStatus())) {
            throw new BaseBusinessException("仅草稿或已停用状态的流程定义允许发布");
        }
        ProcessDefinitionBytearrayDO draft = selectBytearray(id, ProcessConstants.VERSION_DRAFT);
        if (draft == null || draft.getRawData() == null) {
            throw new BaseBusinessException("草稿版本画布数据不存在，无法发布");
        }

        ProcessDefinitionFormDO globalForm = definitionFormMapper.selectOne(
                Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                        .eq(ProcessDefinitionFormDO::getProcessDefinitionId, id)
                        .eq(ProcessDefinitionFormDO::getVersion, ProcessConstants.VERSION_DRAFT)
                        .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_GLOBAL)
                        .last("LIMIT 1"));

        // 1. 直接基于内存 BpmnModel 校验，消除多余 XML 往返解析；同时校验网关条件与表单版本
        BpmnBuildResult buildResult = flowableFacade.buildBpmn(
                definition.getProcessKey(),
                definition.getProcessName(),
                definition.getProcessDescription(),
                draft.getRawData(),
                globalForm);
        flowableFacade.validateBpmnModel(buildResult.bpmnModel());
        gatewayConditionValidator.validate(buildResult.gatewayConditions());
        processFormService.validateFormBindingsForDeploy(id, ProcessConstants.VERSION_DRAFT);

        // 2. 部署到 Flowable 引擎并取得新数字版本号
        RepositoryService repositoryService = requireRepositoryService();
        repositoryService.createDeployment()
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
        String newVersion = String.valueOf(deployed.getVersion());

        // 3. 将编译好的 XML 写入 DRAFT，再完整复制到新版本（含 xml）并清理 DRAFT
        draft.setXml(buildResult.xmlStr().getBytes(StandardCharsets.UTF_8));
        bytearrayMapper.updateById(draft);

        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        copyVersionArtifacts(id, ProcessConstants.VERSION_DRAFT, newVersion, currentUserId);
        deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);

        definition.setStatus(ProcessConstants.DEF_STATUS_PUBLISHED)
                .setVersion(newVersion)
                .setUpdateTime(LocalDateTime.now());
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

        deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);
        if (StringUtils.hasText(latestVersion) && !ProcessConstants.VERSION_DRAFT.equals(latestVersion)) {
            copyVersionArtifacts(id, latestVersion, ProcessConstants.VERSION_DRAFT, currentUserId);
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
        ProcessDefinitionBytearrayDO targetSnapshot = selectBytearray(id, targetVersion);
        if (targetSnapshot == null) {
            throw new BaseBusinessException("指定的历史版本不存在: " + targetVersion);
        }

        String currentUserId = String.valueOf(SecurityUtils.getUserId());
        deleteVersionArtifacts(id, ProcessConstants.VERSION_DRAFT);
        copyVersionArtifacts(id, targetVersion, ProcessConstants.VERSION_DRAFT, currentUserId);

        // 同步将主表状态与当前版本切回草稿，避免 info(id, null) 错读旧发布版本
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

        ProcessDefinitionBytearrayDO bytearray = selectBytearray(id, queryVersion);
        if (StringUtils.hasText(version) && bytearray == null) {
            throw new BaseBusinessException("指定版本的流程快照不存在: " + version);
        }

        ProcessDefinitionDetailVO vo = ProcessConvert.INSTANCE.toDefinitionDetailVO(definition);
        vo.setVersion(queryVersion);
        vo.setDeletable(isDeletable(definition));
        if (bytearray != null) {
            vo.setRawData(bytearray.getRawData());
            if (bytearray.getXml() != null && bytearray.getXml().length > 0) {
                vo.setXmlStr(new String(bytearray.getXml(), StandardCharsets.UTF_8));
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
        List<ProcessDefinitionDO> records = mpPage.getRecords();
        List<ProcessDefinitionVO> voList = ProcessConvert.INSTANCE.toDefinitionVOList(records);
        enrichDefinitionSummaries(voList);
        return PageResult.of(voList, mpPage.getTotal(), mpPage.getCurrent(), mpPage.getSize());
    }

    @Override
    public List<ProcessDefinitionVO> deployList(String processCategory) {
        List<ProcessDefinitionDO> list = definitionMapper.selectList(
                Wrappers.<ProcessDefinitionDO>lambdaQuery()
                        .eq(ProcessDefinitionDO::getStatus, ProcessConstants.DEF_STATUS_PUBLISHED)
                        .eq(StringUtils.hasText(processCategory), ProcessDefinitionDO::getProcessCategory, processCategory)
                        .orderByDesc(ProcessDefinitionDO::getUpdateTime, ProcessDefinitionDO::getId));
        List<ProcessDefinitionVO> voList = ProcessConvert.INSTANCE.toDefinitionVOList(list);
        enrichDefinitionSummaries(voList);
        return voList;
    }

    @Override
    public List<ProcessDefinitionVersionVO> versionList(Integer id) {
        List<ProcessDefinitionBytearrayDO> list = bytearrayMapper.selectList(
                Wrappers.<ProcessDefinitionBytearrayDO>lambdaQuery()
                        .select(ProcessDefinitionBytearrayDO::getId,
                                ProcessDefinitionBytearrayDO::getProcessDefinitionId,
                                ProcessDefinitionBytearrayDO::getVersion,
                                ProcessDefinitionBytearrayDO::getCreateBy,
                                ProcessDefinitionBytearrayDO::getCreateTime)
                        .eq(ProcessDefinitionBytearrayDO::getProcessDefinitionId, id)
                        .ne(ProcessDefinitionBytearrayDO::getVersion, ProcessConstants.VERSION_DRAFT));

        List<ProcessDefinitionVersionVO> voList = new ArrayList<>(ProcessConvert.INSTANCE.toVersionVOList(list));
        voList.sort(Comparator.comparingInt((ProcessDefinitionVersionVO v) -> parseVersionSafe(v.getVersion())).reversed());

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
        StartEvent startEvent = flowableFacade.getStartEvent(definition.getProcessKey(), definition.getVersion());

        ProcessStartInfoVO vo = ProcessConvert.INSTANCE.toStartInfoVO(definition);
        vo.setStartForm(processFormService.renderStartForm(definition.getId(), definition.getVersion(), startEvent.getId()));
        vo.setNextUserTaskInfos(flowableFacade.findStartNextUserTaskInfos(definition.getProcessKey(), definition.getVersion()));
        return vo;
    }

    @Override
    public List<SelectOption> delegateExpressions() {
        return List.of(new SelectOption("delegateDemoService", "演示服务"));
    }

    /* ========== 私有收敛辅助方法 ========== */

    private void deleteVersionArtifacts(Integer defId, String version) {
        bytearrayMapper.deleteByDefAndVersion(defId, version);
        definitionFormMapper.deleteByDefAndVersion(defId, version);
        fieldPermissionMapper.deleteByDefAndVersion(defId, version);
        deleteGatewayConditions(defId, version);
    }

    private void deleteAllVersionArtifacts(Integer defId) {
        bytearrayMapper.deleteAllByDef(defId);
        definitionFormMapper.deleteAllByDef(defId);
        fieldPermissionMapper.deleteAllByDef(defId);
        deleteGatewayConditions(defId, null);
    }

    private void copyVersionArtifacts(Integer defId, String sourceVersion, String targetVersion, String userId) {
        bytearrayMapper.copyVersion(defId, sourceVersion, targetVersion);
        definitionFormMapper.copyVersion(defId, sourceVersion, targetVersion);
        fieldPermissionMapper.copyVersion(defId, sourceVersion, targetVersion);
        List<ProcessGatewayConditionVO> sourceConditions = loadGatewayConditionVOs(defId, sourceVersion);
        replaceGatewayConditions(defId, targetVersion, sourceConditions, userId);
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
            ProcessGatewayConditionDO entity = new ProcessGatewayConditionDO()
                    .setProcessDefinitionId(defId)
                    .setVersion(version)
                    .setSequenceFlowId(condition.getSequenceFlowId())
                    .setSourceNodeId(condition.getSourceNodeId())
                    .setTargetNodeId(condition.getTargetNodeId())
                    .setConditionType(condition.getConditionType())
                    .setIsDefault(Boolean.TRUE.equals(condition.getIsDefault()))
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
        long publishedCount = bytearrayMapper.selectCount(Wrappers.<ProcessDefinitionBytearrayDO>lambdaQuery()
                .eq(ProcessDefinitionBytearrayDO::getProcessDefinitionId, definition.getId())
                .ne(ProcessDefinitionBytearrayDO::getVersion, ProcessConstants.VERSION_DRAFT));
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
            bytearrayMapper.selectList(Wrappers.<ProcessDefinitionBytearrayDO>lambdaQuery()
                            .select(ProcessDefinitionBytearrayDO::getProcessDefinitionId)
                            .in(ProcessDefinitionBytearrayDO::getProcessDefinitionId, draftDefIds)
                            .ne(ProcessDefinitionBytearrayDO::getVersion, ProcessConstants.VERSION_DRAFT))
                    .forEach(item -> everPublishedDefIds.add(item.getProcessDefinitionId()));
        }
        for (ProcessDefinitionVO vo : voList) {
            vo.setCreateByName(nameMap.getOrDefault(vo.getCreateBy(), vo.getCreateBy()));
            boolean canDelete = ProcessConstants.DEF_STATUS_DRAFT.equals(vo.getStatus())
                    && !everPublishedDefIds.contains(vo.getId());
            vo.setDeletable(canDelete);
        }
    }

    private ProcessDefinitionBytearrayDO selectBytearray(Integer defId, String version) {
        return bytearrayMapper.selectOne(Wrappers.<ProcessDefinitionBytearrayDO>lambdaQuery()
                .eq(ProcessDefinitionBytearrayDO::getProcessDefinitionId, defId)
                .eq(ProcessDefinitionBytearrayDO::getVersion, version)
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
        if (ProcessCategoryEnum.of(category) == null) {
            throw new BaseBusinessException("流程分类不合法: " + category);
        }
    }

    private String generateProcessKey() {
        StringBuilder sb = new StringBuilder(ProcessConstants.PROCESS_KEY_PREFIX);
        for (int i = 0; i < 10; i++) {
            sb.append(LETTERS.charAt(RANDOM.nextInt(LETTERS.length())));
        }
        return sb.toString();
    }

    private int parseVersionSafe(String version) {
        if (!StringUtils.hasText(version)) {
            return 0;
        }
        try {
            return Integer.parseInt(version.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private RepositoryService requireRepositoryService() {
        RepositoryService service = repositoryServiceProvider.getIfAvailable();
        if (service == null) {
            throw new BaseBusinessException("Flowable 流程引擎未启用");
        }
        return service;
    }

}

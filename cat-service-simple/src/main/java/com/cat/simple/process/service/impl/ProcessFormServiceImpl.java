package com.cat.simple.process.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.mapper.ProcessDefinitionFormMapper;
import com.cat.simple.process.mapper.ProcessInstanceFormMapper;
import com.cat.simple.process.mapper.ProcessInstanceMapper;
import com.cat.simple.process.mapper.ProcessNodeFieldPermissionMapper;
import com.cat.simple.process.model.convert.ProcessConvert;
import com.cat.simple.process.model.entity.ProcessDefinitionFormDO;
import com.cat.simple.process.model.entity.ProcessInstanceDO;
import com.cat.simple.process.model.entity.ProcessInstanceFormDO;
import com.cat.simple.process.model.entity.ProcessNodeFieldPermissionDO;
import com.cat.simple.process.model.vo.ProcessDefinitionFormVO;
import com.cat.simple.process.model.vo.ProcessNodeFieldPermissionVO;
import com.cat.simple.process.model.vo.TaskFormVO;
import com.cat.simple.process.service.ProcessFormService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 流程表单与节点字段权限协同服务实现
 * <p>
 * 严格通过 {@link DynamicFormService} 跨域交互，严禁直连 {@code form} 域 Mapper。
 * </p>
 */
@Service
@RequiredArgsConstructor
public class ProcessFormServiceImpl implements ProcessFormService {

    private final ProcessInstanceMapper processInstanceMapper;
    private final ProcessInstanceFormMapper processInstanceFormMapper;
    private final ProcessDefinitionFormMapper processDefinitionFormMapper;
    private final ProcessNodeFieldPermissionMapper processNodeFieldPermissionMapper;
    private final DynamicFormService dynamicFormService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveDraftBindings(Integer processDefinitionId,
                                  ProcessDefinitionFormDO globalFormBinding,
                                  List<ProcessDefinitionFormDO> nodeFormBindings,
                                  List<ProcessNodeFieldPermissionDO> nodeFieldPermissions,
                                  String userId) {
        LocalDateTime now = LocalDateTime.now();

        // 1. 覆写草稿全局表单绑定
        processDefinitionFormMapper.delete(Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                .eq(ProcessDefinitionFormDO::getVersion, ProcessConstants.VERSION_DRAFT)
                .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_GLOBAL));
        if (globalFormBinding != null && StringUtils.hasText(globalFormBinding.getFormId())) {
            validatePublishedFormBinding(globalFormBinding.getFormId(), globalFormBinding.getFormVersion());
            ProcessDefinitionFormDO toInsert = new ProcessDefinitionFormDO()
                    .setProcessDefinitionId(processDefinitionId)
                    .setVersion(ProcessConstants.VERSION_DRAFT)
                    .setFormId(globalFormBinding.getFormId())
                    .setFormVersion(globalFormBinding.getFormVersion())
                    .setBindType(ProcessConstants.BIND_TYPE_GLOBAL)
                    .setNodeId(null)
                    .setInheritMainForm(null)
                    .setCreateBy(userId)
                    .setCreateTime(now);
            processDefinitionFormMapper.insert(toInsert);
        }

        // 2. 覆写草稿节点表单绑定
        processDefinitionFormMapper.delete(Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                .eq(ProcessDefinitionFormDO::getVersion, ProcessConstants.VERSION_DRAFT)
                .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_NODE));
        if (!CollectionUtils.isEmpty(nodeFormBindings)) {
            for (ProcessDefinitionFormDO binding : nodeFormBindings) {
                if (binding == null || !StringUtils.hasText(binding.getNodeId())) {
                    continue;
                }
                if (StringUtils.hasText(binding.getFormId())) {
                    validatePublishedFormBinding(binding.getFormId(), binding.getFormVersion());
                }
                ProcessDefinitionFormDO toInsert = new ProcessDefinitionFormDO()
                        .setProcessDefinitionId(processDefinitionId)
                        .setVersion(ProcessConstants.VERSION_DRAFT)
                        .setFormId(binding.getFormId())
                        .setFormVersion(binding.getFormVersion())
                        .setBindType(ProcessConstants.BIND_TYPE_NODE)
                        .setNodeId(binding.getNodeId())
                        .setInheritMainForm(binding.getInheritMainForm())
                        .setCreateBy(userId)
                        .setCreateTime(now);
                processDefinitionFormMapper.insert(toInsert);
            }
        }

        // 3. 覆写草稿节点字段权限
        processNodeFieldPermissionMapper.deleteByDefAndVersion(processDefinitionId, ProcessConstants.VERSION_DRAFT);
        if (!CollectionUtils.isEmpty(nodeFieldPermissions)) {
            for (ProcessNodeFieldPermissionDO permission : nodeFieldPermissions) {
                if (permission == null || !StringUtils.hasText(permission.getNodeId())
                        || !StringUtils.hasText(permission.getFieldKey())) {
                    continue;
                }
                ProcessNodeFieldPermissionDO toInsert = new ProcessNodeFieldPermissionDO()
                        .setProcessDefinitionId(processDefinitionId)
                        .setVersion(ProcessConstants.VERSION_DRAFT)
                        .setNodeId(permission.getNodeId())
                        .setFieldKey(permission.getFieldKey())
                        .setPermission(permission.getPermission())
                        .setCreateBy(userId)
                        .setCreateTime(now);
                processNodeFieldPermissionMapper.insert(toInsert);
            }
        }
    }

    @Override
    public ProcessDefinitionFormVO getGlobalFormBinding(Integer processDefinitionId, String version) {
        ProcessDefinitionFormDO binding = findGlobalBinding(processDefinitionId, version);
        return binding == null ? null : ProcessConvert.INSTANCE.toFormBindingVO(binding);
    }

    @Override
    public List<ProcessDefinitionFormVO> listNodeFormBindings(Integer processDefinitionId, String version) {
        List<ProcessDefinitionFormDO> list = processDefinitionFormMapper.selectList(
                Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                        .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessDefinitionFormDO::getVersion, version)
                        .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_NODE));
        return ProcessConvert.INSTANCE.toFormBindingVOList(list);
    }

    @Override
    public List<ProcessNodeFieldPermissionVO> listNodeFieldPermissions(Integer processDefinitionId, String version) {
        List<ProcessNodeFieldPermissionDO> list = processNodeFieldPermissionMapper.selectList(
                Wrappers.<ProcessNodeFieldPermissionDO>lambdaQuery()
                        .eq(ProcessNodeFieldPermissionDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessNodeFieldPermissionDO::getVersion, version));
        return ProcessConvert.INSTANCE.toFieldPermissionVOList(list);
    }

    @Override
    public void validateFormBindingsForDeploy(Integer processDefinitionId, String version) {
        List<ProcessDefinitionFormDO> bindings = processDefinitionFormMapper.selectList(
                Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                        .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessDefinitionFormDO::getVersion, version));
        for (ProcessDefinitionFormDO binding : bindings) {
            if (StringUtils.hasText(binding.getFormId())) {
                validatePublishedFormBinding(binding.getFormId(), binding.getFormVersion());
            }
        }
    }

    @Override
    public TaskFormVO renderStartForm(Integer processDefinitionId, String version, String startNodeId) {
        NodeFormContext ctx = resolveNodeFormContext(processDefinitionId, version, startNodeId);
        if (ctx == null || !ctx.inheritMainForm() || ctx.globalBinding() == null) {
            return null;
        }
        String formId = ctx.globalBinding().getFormId();
        String formVersion = ctx.globalBinding().getFormVersion();
        dynamicFormService.assertPublishedVersionExists(formId, formVersion);
        DynamicFormVO form = dynamicFormService.info(formId, formVersion, true);
        applyFieldPermissions(form, ctx.permissions());
        return new TaskFormVO().setGlobalForm(form);
    }

    @Override
    public TaskFormVO renderTaskForm(Integer processInstanceId, String nodeId) {
        if (!StringUtils.hasText(nodeId)) {
            return renderTaskForm(processInstanceId, null, null, null);
        }
        ProcessInstanceDO instance = processInstanceMapper.selectById(processInstanceId);
        if (instance == null) {
            return null;
        }
        return renderTaskForm(processInstanceId, instance.getProcessDefinitionId(),
                instance.getProcessDefinitionVersion(), nodeId);
    }

    @Override
    public TaskFormVO renderTaskForm(Integer processInstanceId,
                                     Integer processDefinitionId,
                                     String processVersion,
                                     String nodeId) {
        ProcessInstanceFormDO mainInstanceForm = findMainInstanceForm(processInstanceId);
        if (mainInstanceForm == null || !StringUtils.hasText(mainInstanceForm.getFormInstanceId())) {
            return null;
        }
        List<ProcessNodeFieldPermissionDO> permissions = Collections.emptyList();
        if (StringUtils.hasText(nodeId)) {
            if (processDefinitionId == null || !StringUtils.hasText(processVersion)) {
                return null;
            }
            ProcessDefinitionFormDO nodeBinding = findNodeBinding(processDefinitionId, processVersion, nodeId);
            if (nodeBinding == null || !ProcessConstants.INHERIT_MAIN_FORM_YES.equals(nodeBinding.getInheritMainForm())) {
                return null;
            }
            permissions = processNodeFieldPermissionMapper.selectList(
                    Wrappers.<ProcessNodeFieldPermissionDO>lambdaQuery()
                            .eq(ProcessNodeFieldPermissionDO::getProcessDefinitionId, processDefinitionId)
                            .eq(ProcessNodeFieldPermissionDO::getVersion, processVersion)
                            .eq(ProcessNodeFieldPermissionDO::getNodeId, nodeId));
        }
        DynamicFormVO form = dynamicFormService.infoInstance(mainInstanceForm.getFormInstanceId());
        applyFieldPermissions(form, permissions);
        return new TaskFormVO().setGlobalForm(form);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveGlobalFormData(Integer processInstanceId,
                                   Integer processDefinitionId,
                                   String processVersion,
                                   String nodeId,
                                   Map<String, Object> globalFormData,
                                   String userId) {
        if (globalFormData == null) {
            return;
        }
        ProcessInstanceFormDO existing = findMainInstanceForm(processInstanceId);
        if (existing != null && StringUtils.hasText(existing.getFormInstanceId())) {
            FormDataSubmitDTO submitDTO = new FormDataSubmitDTO()
                    .setFormId(existing.getFormId())
                    .setVersion(existing.getFormVersion())
                    .setFormInstanceId(existing.getFormInstanceId())
                    .setData(globalFormData);
            dynamicFormService.saveFormData(submitDTO, userId);
            return;
        }

        ProcessDefinitionFormDO globalBinding = findGlobalBinding(processDefinitionId, processVersion);
        if (globalBinding == null || !StringUtils.hasText(globalBinding.getFormId())) {
            return;
        }
        FormDataSubmitDTO submitDTO = new FormDataSubmitDTO()
                .setFormId(globalBinding.getFormId())
                .setVersion(globalBinding.getFormVersion())
                .setData(globalFormData);
        String formInstanceId = dynamicFormService.saveFormData(submitDTO, userId);

        ProcessInstanceFormDO relation = new ProcessInstanceFormDO()
                .setProcessInstanceId(processInstanceId)
                .setNodeId(null)
                .setFormId(globalBinding.getFormId())
                .setFormVersion(globalBinding.getFormVersion())
                .setFormInstanceId(formInstanceId)
                .setCreateBy(userId)
                .setCreateTime(LocalDateTime.now());
        processInstanceFormMapper.insert(relation);
    }

    @Override
    public Map<String, Object> getGlobalFieldValues(Integer processInstanceId) {
        ProcessInstanceFormDO mainInstanceForm = findMainInstanceForm(processInstanceId);
        if (mainInstanceForm == null || !StringUtils.hasText(mainInstanceForm.getFormInstanceId())) {
            return Collections.emptyMap();
        }
        List<DynamicFormFieldVO> fields = dynamicFormService.listFieldInstances(mainInstanceForm.getFormInstanceId());
        if (CollectionUtils.isEmpty(fields)) {
            return Collections.emptyMap();
        }
        Map<String, Object> values = new LinkedHashMap<>(fields.size());
        for (DynamicFormFieldVO field : fields) {
            if (field != null && StringUtils.hasText(field.getFieldId())) {
                values.putIfAbsent(field.getFieldId(), field.getValue());
            }
        }
        return values;
    }

    private ProcessDefinitionFormDO findGlobalBinding(Integer processDefinitionId, String version) {
        return processDefinitionFormMapper.selectOne(Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                .eq(ProcessDefinitionFormDO::getVersion, version)
                .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_GLOBAL)
                .last("LIMIT 1"));
    }

    private ProcessInstanceFormDO findMainInstanceForm(Integer processInstanceId) {
        return processInstanceFormMapper.selectOne(Wrappers.<ProcessInstanceFormDO>lambdaQuery()
                .eq(ProcessInstanceFormDO::getProcessInstanceId, processInstanceId)
                .isNull(ProcessInstanceFormDO::getNodeId)
                .last("LIMIT 1"));
    }

    private ProcessDefinitionFormDO findNodeBinding(Integer processDefinitionId, String version, String nodeId) {
        return processDefinitionFormMapper.selectOne(
                Wrappers.<ProcessDefinitionFormDO>lambdaQuery()
                        .eq(ProcessDefinitionFormDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessDefinitionFormDO::getVersion, version)
                        .eq(ProcessDefinitionFormDO::getBindType, ProcessConstants.BIND_TYPE_NODE)
                        .eq(ProcessDefinitionFormDO::getNodeId, nodeId)
                        .last("LIMIT 1"));
    }

    private NodeFormContext resolveNodeFormContext(Integer processDefinitionId, String version, String nodeId) {
        if (!StringUtils.hasText(version) || !StringUtils.hasText(nodeId)) {
            return null;
        }
        ProcessDefinitionFormDO nodeBinding = findNodeBinding(processDefinitionId, version, nodeId);
        if (nodeBinding == null || !ProcessConstants.INHERIT_MAIN_FORM_YES.equals(nodeBinding.getInheritMainForm())) {
            return null;
        }
        ProcessDefinitionFormDO globalBinding = findGlobalBinding(processDefinitionId, version);
        if (globalBinding == null) {
            return null;
        }
        List<ProcessNodeFieldPermissionDO> permissions = processNodeFieldPermissionMapper.selectList(
                Wrappers.<ProcessNodeFieldPermissionDO>lambdaQuery()
                        .eq(ProcessNodeFieldPermissionDO::getProcessDefinitionId, processDefinitionId)
                        .eq(ProcessNodeFieldPermissionDO::getVersion, version)
                        .eq(ProcessNodeFieldPermissionDO::getNodeId, nodeId));
        return new NodeFormContext(globalBinding, permissions, true);
    }

    private void validatePublishedFormBinding(String formId, String formVersion) {
        if (!StringUtils.hasText(formVersion)) {
            throw new BaseBusinessException("绑定的动态表单版本不能为空");
        }
        if (ProcessConstants.VERSION_DRAFT.equals(formVersion)) {
            throw new BaseBusinessException("禁止绑定草稿(DRAFT)版本的动态表单");
        }
        dynamicFormService.assertPublishedVersionExists(formId, formVersion);
    }

    private void applyFieldPermissions(DynamicFormVO form, List<ProcessNodeFieldPermissionDO> permissions) {
        if (form == null) {
            return;
        }
        Map<String, String> permMap = CollectionUtils.isEmpty(permissions)
                ? Collections.emptyMap()
                : permissions.stream()
                .filter(p -> p != null && StringUtils.hasText(p.getFieldKey()))
                .collect(Collectors.toMap(
                        ProcessNodeFieldPermissionDO::getFieldKey,
                        ProcessNodeFieldPermissionDO::getPermission,
                        (a, b) -> b));

        List<DynamicFormFieldVO> allFields = new ArrayList<>();
        if (form.getFields() != null) {
            allFields.addAll(form.getFields());
        }
        if (form.getGroups() != null) {
            for (DynamicFormFieldGroupVO group : form.getGroups()) {
                if (group != null && group.getFields() != null) {
                    allFields.addAll(group.getFields());
                }
            }
        }
        for (DynamicFormFieldVO field : allFields) {
            if (field != null && StringUtils.hasText(field.getFieldId())) {
                field.setPermission(permMap.getOrDefault(field.getFieldId(), ProcessConstants.PERM_VISIBLE));
            }
        }
    }

    private record NodeFormContext(
            ProcessDefinitionFormDO globalBinding,
            List<ProcessNodeFieldPermissionDO> permissions,
            boolean inheritMainForm
    ) {
    }

}

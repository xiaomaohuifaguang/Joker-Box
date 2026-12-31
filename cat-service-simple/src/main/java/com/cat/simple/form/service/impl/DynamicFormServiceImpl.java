package com.cat.simple.form.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.cat.common.cache.CacheService;
import com.cat.common.exception.BaseBusinessException;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.common.mybatis.util.PageUtils;
import com.cat.common.mybatis.util.TransactionUtils;
import com.cat.common.security.model.LoginUser;
import com.cat.common.security.util.SecurityUtils;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.AbstractCustomFieldHandler;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.field.custom.OrgSelectorFieldHandler;
import com.cat.simple.form.field.custom.OrgUserSelectorFieldHandler;
import com.cat.simple.form.field.custom.UserSelectorFieldHandler;
import com.cat.simple.form.field.model.CustomActionContext;
import com.cat.simple.form.field.model.FieldDefaultValueContext;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.mapper.DynamicFormFieldGroupMapper;
import com.cat.simple.form.mapper.DynamicFormFieldInstanceMapper;
import com.cat.simple.form.mapper.DynamicFormFieldMapper;
import com.cat.simple.form.mapper.DynamicFormInstanceMapper;
import com.cat.simple.form.mapper.DynamicFormLinkageNodeMapper;
import com.cat.simple.form.mapper.DynamicFormLinkageRuleMapper;
import com.cat.simple.form.mapper.DynamicFormMapper;
import com.cat.simple.form.mapper.DynamicFormPublishHistoryMapper;
import com.cat.simple.form.model.convert.DynamicFormConvert;
import com.cat.simple.form.model.dto.CustomFieldActionDTO;
import com.cat.simple.form.model.dto.DynamicFormCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageNodeDTO;
import com.cat.simple.form.model.dto.DynamicFormLinkageRuleDTO;
import com.cat.simple.form.model.dto.DynamicFormQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormUpdateDTO;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.entity.DynamicFormDO;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.entity.DynamicFormFieldGroupDO;
import com.cat.simple.form.model.entity.DynamicFormFieldInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDO;
import com.cat.simple.form.model.entity.DynamicFormInstanceDetail;
import com.cat.simple.form.model.entity.DynamicFormLinkageNodeDO;
import com.cat.simple.form.model.entity.DynamicFormLinkageRuleDO;
import com.cat.simple.form.model.entity.DynamicFormPublishHistoryDO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupVO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageNodeVO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;
import com.cat.simple.form.model.vo.DynamicFormPublishedVersionVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
import com.cat.simple.form.support.FormDataValidator;
import com.cat.simple.form.support.FormSchemaValidator;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 动态表单与表单实例核心业务实现
 */
@Service
@RequiredArgsConstructor
public class DynamicFormServiceImpl implements DynamicFormService {

    private final DynamicFormMapper dynamicFormMapper;
    private final DynamicFormFieldGroupMapper dynamicFormFieldGroupMapper;
    private final DynamicFormFieldMapper dynamicFormFieldMapper;
    private final DynamicFormLinkageRuleMapper dynamicFormLinkageRuleMapper;
    private final DynamicFormLinkageNodeMapper dynamicFormLinkageNodeMapper;
    private final DynamicFormPublishHistoryMapper dynamicFormPublishHistoryMapper;
    private final DynamicFormInstanceMapper dynamicFormInstanceMapper;
    private final DynamicFormFieldInstanceMapper dynamicFormFieldInstanceMapper;
    private final UserService userService;
    private final OrgService orgService;
    private final FormFieldRegistry formFieldRegistry;
    private final CacheService cacheService;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(DynamicFormCreateDTO dto) {
        String userId = currentUserId();
        LocalDateTime now = LocalDateTime.now();

        validateDraftDtoFields(dto.getGroups(), dto.getFields());

        DynamicFormDO form = new DynamicFormDO()
                .setName(dto.getName().trim())
                .setDescription(dto.getDescription())
                .setVersion(FormConstants.VERSION_DRAFT)
                .setStatus(FormConstants.STATUS_DRAFT)
                .setDeleted(FormConstants.DELETED_FALSE)
                .setCreateBy(userId)
                .setCreateTime(now)
                .setUpdateTime(now);
        dynamicFormMapper.insert(form);

        persistSchemaSnapshot(form.getId(), FormConstants.VERSION_DRAFT,
                dto.getGroups(), dto.getFields(), dto.getLinkageRules(), userId, now);
        return form.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(String id) {
        DynamicFormDO existing = requireForm(id);
        if (!FormConstants.STATUS_DRAFT.equals(existing.getStatus())) {
            throw new BaseBusinessException("仅草稿态表单允许删除");
        }
        requireOwnerOrAdmin(existing.getCreateBy(), "仅创建人或管理员可删除该表单");

        deleteAllSchemaSnapshots(existing.getId(), null);
        dynamicFormMapper.deleteById(existing.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(DynamicFormUpdateDTO dto) {
        DynamicFormDO existing = requireForm(dto.getId());
        if (!FormConstants.STATUS_DRAFT.equals(existing.getStatus())
                && !FormConstants.STATUS_STOPPED.equals(existing.getStatus())) {
            throw new BaseBusinessException("已发布表单不可直接编辑，请先停用");
        }
        requireOwnerOrAdmin(existing.getCreateBy(), "仅创建人或管理员可修改该表单");
        validateDraftDtoFields(dto.getGroups(), dto.getFields());

        LocalDateTime now = LocalDateTime.now();
        deleteAllSchemaSnapshots(existing.getId(), FormConstants.VERSION_DRAFT);

        existing.setName(dto.getName().trim())
                .setDescription(dto.getDescription())
                .setUpdateTime(now);
        dynamicFormMapper.updateById(existing);

        persistSchemaSnapshot(existing.getId(), FormConstants.VERSION_DRAFT,
                dto.getGroups(), dto.getFields(), dto.getLinkageRules(), existing.getCreateBy(), now);
    }

    @Override
    public DynamicFormVO info(String id, String version) {
        return info(id, version, false);
    }

    @Override
    public DynamicFormVO info(String id, String version, boolean resolveDefault) {
        DynamicFormDO form = requireForm(id);
        String targetVersion;
        if (FormConstants.STATUS_PUBLISHED.equals(form.getStatus())) {
            targetVersion = StringUtils.hasText(version) ? version.trim() : form.getVersion();
        } else if (FormConstants.STATUS_STOPPED.equals(form.getStatus())) {
            targetVersion = StringUtils.hasText(version) ? version.trim() : FormConstants.VERSION_DRAFT;
        } else {
            targetVersion = FormConstants.VERSION_DRAFT;
        }
        return assembleFormVO(form, targetVersion, null, resolveDefault);
    }

    @Override
    public List<FieldTypeDescriptor> listFieldTypes() {
        return effectiveRegistry().listDescriptors();
    }

    @Override
    public Object executeCustomAction(CustomFieldActionDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getCustomType()) || !StringUtils.hasText(dto.getAction())) {
            throw new BaseBusinessException("自定义字段动作参数不完整");
        }
        AbstractCustomFieldHandler<?, ?> handler = effectiveRegistry().getRequiredCustomHandler(dto.getCustomType());
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        CustomActionContext ctx = new CustomActionContext(
                dto.getFormId(),
                dto.getFieldId(),
                dto.getFormData(),
                loginUser
        );
        return handler.handleAction(dto.getAction().trim(), dto.getParams(), ctx);
    }

    @Override
    public PageResult<DynamicFormVO> queryPage(DynamicFormQueryDTO query) {
        IPage<DynamicFormDO> page = dynamicFormMapper.selectFormPage(PageUtils.toPage(query), query);
        PageResult<DynamicFormVO> result = PageUtils.toPageResult(page, DynamicFormConvert.INSTANCE::toFormVO);
        fillCreateByNames(result.getRecords());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String deploy(String formId) {
        DynamicFormDO form = requireForm(formId);
        if (!FormConstants.STATUS_DRAFT.equals(form.getStatus())
                && !FormConstants.STATUS_STOPPED.equals(form.getStatus())) {
            throw new BaseBusinessException("仅草稿态或已停用表单允许发布");
        }
        requireOwnerOrAdmin(form.getCreateBy(), "仅创建人或管理员可发布该表单");

        DynamicFormVO draftForm = assembleFormVO(form, FormConstants.VERSION_DRAFT, null, false);
        FormSchemaValidator.validateBeforeDeploy(draftForm, effectiveRegistry());

        int nextVersionNum = 1;
        if (StringUtils.hasText(form.getVersion()) && !FormConstants.VERSION_DRAFT.equals(form.getVersion())) {
            nextVersionNum = parseVersionNumber(form.getVersion()) + 1;
        }
        String newVersion = String.valueOf(nextVersionNum);
        String operatorId = currentUserId();
        LocalDateTime now = LocalDateTime.now();

        copySnapshot(formId, FormConstants.VERSION_DRAFT, newVersion, operatorId, now);
        deleteAllSchemaSnapshots(formId, FormConstants.VERSION_DRAFT);

        form.setVersion(newVersion)
                .setStatus(FormConstants.STATUS_PUBLISHED)
                .setUpdateTime(now);
        dynamicFormMapper.updateById(form);

        dynamicFormPublishHistoryMapper.insert(new DynamicFormPublishHistoryDO()
                .setFormId(formId)
                .setVersion(newVersion)
                .setCreateBy(operatorId)
                .setCreateTime(now));
        if (cacheService != null) {
            // 遵守 getOrLoad 新增清缓存红线，防发布前空值短缓存残留
            TransactionUtils.afterCommit(() ->
                    cacheService.delete(FormConstants.PUBLISHED_FORM_SCHEMA, formId, newVersion));
        }
        return newVersion;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void stop(String formId) {
        DynamicFormDO form = requireForm(formId);
        if (!FormConstants.STATUS_PUBLISHED.equals(form.getStatus())) {
            throw new BaseBusinessException("仅已发布表单允许停用");
        }
        requireOwnerOrAdmin(form.getCreateBy(), "仅创建人或管理员可停用该表单");

        String latestVersion = form.getVersion();
        String operatorId = currentUserId();
        LocalDateTime now = LocalDateTime.now();

        deleteAllSchemaSnapshots(formId, FormConstants.VERSION_DRAFT);
        if (StringUtils.hasText(latestVersion) && !FormConstants.VERSION_DRAFT.equals(latestVersion)) {
            copySnapshot(formId, latestVersion, FormConstants.VERSION_DRAFT, operatorId, now);
        }

        form.setStatus(FormConstants.STATUS_STOPPED)
                .setUpdateTime(now);
        dynamicFormMapper.updateById(form);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String submit(FormDataSubmitDTO dto) {
        if (dto == null || !StringUtils.hasText(dto.getFormId())) {
            throw new BaseBusinessException("表单 ID 不能为空");
        }
        DynamicFormInstanceDO existingInstance = null;
        String version;
        if (StringUtils.hasText(dto.getFormInstanceId())) {
            existingInstance = dynamicFormInstanceMapper.selectById(dto.getFormInstanceId());
            if (existingInstance == null) {
                throw new BaseBusinessException("表单实例不存在");
            }
            if (!Objects.equals(existingInstance.getFormId(), dto.getFormId())) {
                throw new BaseBusinessException("表单实例与当前表单不匹配");
            }
            version = resolvePublishedVersion(existingInstance.getFormId(), existingInstance.getVersion());
        } else {
            version = resolvePublishedVersion(dto.getFormId(), dto.getVersion());
        }

        List<DynamicFormFieldDO> fields = loadFieldDOs(dto.getFormId(), version);
        if (CollectionUtils.isEmpty(fields)) {
            throw new BaseBusinessException("表单模板为空，无法提交: " + dto.getFormId());
        }

        Map<String, Object> submittedData = dto.getData() == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(dto.getData());
        List<DynamicFormLinkageRuleVO> rules = loadLinkageRules(dto.getFormId(), version);
        FormDataValidator.validate(fields, submittedData, rules, effectiveRegistry(), SecurityUtils.getLoginUserOrNull());

        String userId = currentUserId();
        LocalDateTime now = LocalDateTime.now();

        DynamicFormInstanceDO instance = existingInstance;
        if (instance == null) {
            instance = new DynamicFormInstanceDO()
                    .setFormId(dto.getFormId())
                    .setVersion(version)
                    .setCreateBy(userId)
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            instance.mergeFormData(submittedData);
            dynamicFormInstanceMapper.insert(instance);
        } else {
            instance.setUpdateTime(now);
            instance.mergeFormData(submittedData);
            dynamicFormInstanceMapper.updateById(instance);
        }

        syncFieldInstances(instance.getId(), version, fields, submittedData, true, userId, now);
        return instance.getId();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String saveFormData(FormDataSubmitDTO dto, String userId) {
        if (dto == null) {
            throw new BaseBusinessException("表单提交数据不能为空");
        }
        LocalDateTime now = LocalDateTime.now();
        Map<String, Object> incomingData = dto.getData() == null
                ? new LinkedHashMap<>()
                : new LinkedHashMap<>(dto.getData());

        DynamicFormInstanceDO instance;
        String version;
        List<DynamicFormFieldDO> fields;
        if (StringUtils.hasText(dto.getFormInstanceId())) {
            instance = dynamicFormInstanceMapper.selectById(dto.getFormInstanceId());
            if (instance == null) {
                throw new BaseBusinessException("表单实例不存在");
            }
            version = resolvePublishedVersion(instance.getFormId(), instance.getVersion());
            fields = loadFieldDOs(instance.getFormId(), version);
            trimUnknownKeys(fields, incomingData);
            normalizeIncomingData(fields, incomingData);
            instance.setUpdateTime(now);
            instance.mergeFormData(incomingData);
            dynamicFormInstanceMapper.updateById(instance);
        } else {
            if (!StringUtils.hasText(dto.getFormId())) {
                throw new BaseBusinessException("表单 ID 不能为空");
            }
            version = resolvePublishedVersion(dto.getFormId(), dto.getVersion());
            fields = loadFieldDOs(dto.getFormId(), version);
            trimUnknownKeys(fields, incomingData);
            normalizeIncomingData(fields, incomingData);
            instance = new DynamicFormInstanceDO()
                    .setFormId(dto.getFormId())
                    .setVersion(version)
                    .setCreateBy(userId)
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            instance.mergeFormData(incomingData);
            dynamicFormInstanceMapper.insert(instance);
        }

        syncFieldInstances(instance.getId(), version, fields, incomingData, false, userId, now);
        return instance.getId();
    }

    @Override
    public List<DynamicFormPublishedVersionVO> publishedForms(String formId) {
        List<DynamicFormDO> forms = dynamicFormMapper.selectList(
                new LambdaQueryWrapper<DynamicFormDO>()
                        .eq(StringUtils.hasText(formId), DynamicFormDO::getId, formId)
                        .orderByAsc(DynamicFormDO::getName));
        if (CollectionUtils.isEmpty(forms)) {
            return List.of();
        }
        List<String> formIds = forms.stream().map(DynamicFormDO::getId).toList();
        List<DynamicFormPublishHistoryDO> allHistories = dynamicFormPublishHistoryMapper.selectList(
                new LambdaQueryWrapper<DynamicFormPublishHistoryDO>()
                        .in(DynamicFormPublishHistoryDO::getFormId, formIds));
        Map<String, List<DynamicFormPublishHistoryDO>> historyMap = allHistories.stream()
                .collect(Collectors.groupingBy(DynamicFormPublishHistoryDO::getFormId));

        List<DynamicFormPublishedVersionVO> result = new ArrayList<>();
        for (DynamicFormDO form : forms) {
            List<DynamicFormPublishHistoryDO> histories = historyMap.get(form.getId());
            if (CollectionUtils.isEmpty(histories)) {
                continue;
            }
            List<DynamicFormPublishHistoryDO> sorted = histories.stream()
                    .sorted(Comparator.comparingInt((DynamicFormPublishHistoryDO h) -> parseVersionNumber(h.getVersion()))
                            .reversed())
                    .toList();
            List<DynamicFormPublishedVersionVO.VersionItem> items = sorted.stream()
                    .map(h -> new DynamicFormPublishedVersionVO.VersionItem(h.getVersion(), h.getCreateTime()))
                    .toList();
            result.add(new DynamicFormPublishedVersionVO()
                    .setFormId(form.getId())
                    .setFormName(form.getName())
                    .setLatestVersion(sorted.getFirst().getVersion())
                    .setVersions(items));
        }
        return result;
    }

    @Override
    public PageResult<DynamicFormInstanceVO> queryPageInstance(DynamicFormQueryDTO query) {
        IPage<DynamicFormInstanceDetail> page = dynamicFormInstanceMapper
                .selectInstancePage(PageUtils.toPage(query), query);
        return PageUtils.toPageResult(page, DynamicFormConvert.INSTANCE::toInstanceVO);
    }

    @Override
    public DynamicFormVO infoInstance(String formInstanceId) {
        if (!StringUtils.hasText(formInstanceId)) {
            throw new BaseBusinessException("表单实例 ID 不能为空");
        }
        DynamicFormInstanceDO instance = dynamicFormInstanceMapper.selectById(formInstanceId);
        if (instance == null) {
            throw new BaseBusinessException("表单实例不存在");
        }
        DynamicFormDO form = requireForm(instance.getFormId());
        Map<String, Object> dataMap = instance.getFormData() == null ? Map.of() : instance.getFormData();
        return assembleFormVO(form, instance.getVersion(), dataMap, false)
                .setVersion(instance.getVersion())
                .setFormInstanceId(instance.getId());
    }

    @Override
    public void assertPublishedVersionExists(String formId, String formVersion) {
        if (!StringUtils.hasText(formId)) {
            throw new BaseBusinessException("表单 ID 不能为空");
        }
        if (!StringUtils.hasText(formVersion)) {
            throw new BaseBusinessException("表单版本不能为空");
        }
        if (FormConstants.VERSION_DRAFT.equals(formVersion)) {
            throw new BaseBusinessException("禁止绑定 DRAFT 版本表单");
        }
        requireForm(formId);
        boolean exists = dynamicFormPublishHistoryMapper.exists(
                new LambdaQueryWrapper<DynamicFormPublishHistoryDO>()
                        .eq(DynamicFormPublishHistoryDO::getFormId, formId)
                        .eq(DynamicFormPublishHistoryDO::getVersion, formVersion));
        if (!exists) {
            throw new BaseBusinessException("绑定的表单版本不存在: " + formId + "@" + formVersion);
        }
    }

    @Override
    public List<DynamicFormFieldVO> listFieldsByVersion(String formId, String version) {
        return loadFieldDOs(formId, version).stream()
                .map(DynamicFormConvert.INSTANCE::toFieldVO)
                .toList();
    }

    @Override
    public List<DynamicFormFieldVO> listFieldInstances(String formInstanceId) {
        if (!StringUtils.hasText(formInstanceId)) {
            return List.of();
        }
        return dynamicFormInstanceMapper.selectFieldInstances(formInstanceId);
    }

    @Override
    public Boolean evaluateFieldCondition(String formId, String formVersion,
                                          String fieldPath, Object actualValue,
                                          String operator, Object expectedValue) {
        if (!StringUtils.hasText(formId) || !StringUtils.hasText(formVersion) || !StringUtils.hasText(fieldPath)) {
            return null;
        }
        FormFieldRegistry.FieldPath parsed = FormFieldRegistry.splitFieldPath(fieldPath);
        DynamicFormFieldDO field = findFieldDO(formId, formVersion, parsed.rootFieldId());
        if (field == null) {
            return null;
        }
        AbstractFormFieldHandler<?, ?> handler = effectiveRegistry().findHandler(field.getType(), field.getCustomType());
        if (handler == null) {
            return null;
        }
        return handler.compare(field, actualValue, parsed.subKey(), operator, expectedValue);
    }

    @Override
    public void validateFieldCondition(String formId, String formVersion,
                                       String fieldPath, String operator, Object targetValue) {
        if (!StringUtils.hasText(formId) || !StringUtils.hasText(formVersion) || !StringUtils.hasText(fieldPath)) {
            return;
        }
        FormFieldRegistry.FieldPath parsed = FormFieldRegistry.splitFieldPath(fieldPath);
        DynamicFormFieldDO fieldDO = findFieldDO(formId, formVersion, parsed.rootFieldId());
        if (fieldDO == null) {
            throw new BaseBusinessException("网关条件引用的表单字段不存在: " + fieldPath);
        }
        DynamicFormFieldVO fieldVO = DynamicFormConvert.INSTANCE.toFieldVO(fieldDO);
        AbstractFormFieldHandler<?, ?> handler = effectiveRegistry().getRequiredHandler(
                fieldVO.getType(), fieldVO.getCustomType());
        if (!handler.supportsSubKey(fieldVO, parsed.subKey())) {
            throw new BaseBusinessException("网关条件不支持该字段子维度: " + fieldPath);
        }
        String normalizedOp = operator == null ? "" : operator.trim().toUpperCase();
        if (!handler.supportedOperators(fieldVO, parsed.subKey()).contains(normalizedOp)) {
            throw new BaseBusinessException("字段 [" + fieldPath + "] 不支持的网关条件运算符: " + operator);
        }
        handler.validateConditionValue(fieldVO, parsed.subKey(), normalizedOp, targetValue,
                "网关条件字段 [" + fieldPath + "]");
    }

    // ---------- private helpers ----------

    private DynamicFormDO requireForm(String id) {
        if (!StringUtils.hasText(id)) {
            throw new BaseBusinessException("表单 ID 不能为空");
        }
        DynamicFormDO form = dynamicFormMapper.selectById(id);
        if (form == null) {
            throw new BaseBusinessException("动态表单不存在");
        }
        return form;
    }

    private String resolvePublishedVersion(String formId, String requestedVersion) {
        DynamicFormDO form = requireForm(formId);
        String version = StringUtils.hasText(requestedVersion) ? requestedVersion.trim() : form.getVersion();
        if (FormConstants.VERSION_DRAFT.equals(version)) {
            throw new BaseBusinessException("表单未发布，无法提交: " + formId);
        }
        boolean exists = dynamicFormPublishHistoryMapper.exists(
                new LambdaQueryWrapper<DynamicFormPublishHistoryDO>()
                        .eq(DynamicFormPublishHistoryDO::getFormId, form.getId())
                        .eq(DynamicFormPublishHistoryDO::getVersion, version));
        if (!exists) {
            throw new BaseBusinessException("表单或版本不存在: " + formId + "@" + version);
        }
        return version;
    }

    private void validateDraftDtoFields(List<DynamicFormFieldGroupDTO> groups, List<DynamicFormFieldDTO> ungrouped) {
        List<DynamicFormFieldVO> allFields = new ArrayList<>();
        if (!CollectionUtils.isEmpty(groups)) {
            for (DynamicFormFieldGroupDTO group : groups) {
                if (!CollectionUtils.isEmpty(group.getFields())) {
                    group.getFields().stream()
                            .map(DynamicFormConvert.INSTANCE::toFieldVOFromDTO)
                            .forEach(allFields::add);
                }
            }
        }
        if (!CollectionUtils.isEmpty(ungrouped)) {
            ungrouped.stream()
                    .map(DynamicFormConvert.INSTANCE::toFieldVOFromDTO)
                    .forEach(allFields::add);
        }
        FormSchemaValidator.validateDraftFields(allFields, effectiveRegistry());
    }

    private void persistSchemaSnapshot(String formId, String version,
                                       List<DynamicFormFieldGroupDTO> groups,
                                       List<DynamicFormFieldDTO> ungroupedFields,
                                       List<DynamicFormLinkageRuleDTO> rules,
                                       String createBy, LocalDateTime now) {
        if (!CollectionUtils.isEmpty(groups)) {
            for (int i = 0; i < groups.size(); i++) {
                DynamicFormFieldGroupDTO groupDto = groups.get(i);
                String groupId = newUuid32();
                DynamicFormFieldGroupDO groupDO = DynamicFormConvert.INSTANCE.toGroupDO(groupDto)
                        .setId(groupId)
                        .setFormId(formId)
                        .setVersion(version)
                        .setDeleted(FormConstants.DELETED_FALSE)
                        .setCreateBy(createBy)
                        .setCreateTime(now)
                        .setUpdateTime(now);
                if (groupDO.getSort() == null) {
                    groupDO.setSort(i);
                }
                dynamicFormFieldGroupMapper.insert(groupDO);
                persistFields(formId, version, groupId, groupDto.getFields(), createBy, now);
            }
        }
        persistFields(formId, version, null, ungroupedFields, createBy, now);
        persistLinkageRules(formId, version, rules, createBy, now);
    }

    private void persistFields(String formId, String version, String groupId,
                               List<DynamicFormFieldDTO> fieldDtos, String createBy, LocalDateTime now) {
        if (CollectionUtils.isEmpty(fieldDtos)) {
            return;
        }
        for (int i = 0; i < fieldDtos.size(); i++) {
            DynamicFormFieldDO fieldDO = DynamicFormConvert.INSTANCE.toFieldDO(fieldDtos.get(i))
                    .setFormId(formId)
                    .setGroupId(groupId)
                    .setVersion(version)
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(createBy)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            if (fieldDO.getType() == DynamicFormFieldType.CUSTOM) {
                fieldDO.setCustomType(FormFieldRegistry.normalizeCustomType(fieldDO.getCustomType()));
            } else {
                fieldDO.setCustomType(null);
            }
            if (fieldDO.getSort() == null) {
                fieldDO.setSort(i);
            }
            if (fieldDO.getProps() == null) {
                fieldDO.setProps(new HashMap<>());
            }
            dynamicFormFieldMapper.insert(fieldDO);
        }
    }

    private void persistLinkageRules(String formId, String version, List<DynamicFormLinkageRuleDTO> rules,
                                     String createBy, LocalDateTime now) {
        if (CollectionUtils.isEmpty(rules)) {
            return;
        }
        for (int i = 0; i < rules.size(); i++) {
            DynamicFormLinkageRuleDTO ruleDto = rules.get(i);
            DynamicFormLinkageRuleDO ruleDO = DynamicFormConvert.INSTANCE.toRuleDO(ruleDto)
                    .setFormId(formId)
                    .setVersion(version)
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(createBy)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            if (ruleDO.getSortOrder() == null) {
                ruleDO.setSortOrder(i);
            }
            if (ruleDO.getEnable() == null) {
                ruleDO.setEnable(Boolean.TRUE);
            }
            dynamicFormLinkageRuleMapper.insert(ruleDO);
            persistLinkageNodes(formId, version, ruleDO.getId(), null, ruleDto.getConditionTree(), createBy, now);
        }
    }

    private void persistLinkageNodes(String formId, String version, String ruleId, String parentId,
                                     List<DynamicFormLinkageNodeDTO> nodes, String createBy, LocalDateTime now) {
        if (CollectionUtils.isEmpty(nodes)) {
            return;
        }
        for (int i = 0; i < nodes.size(); i++) {
            DynamicFormLinkageNodeDTO nodeDto = nodes.get(i);
            DynamicFormLinkageNodeDO nodeDO = DynamicFormConvert.INSTANCE.toNodeDO(nodeDto)
                    .setRuleId(ruleId)
                    .setFormId(formId)
                    .setVersion(version)
                    .setParentId(parentId)
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(createBy)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            if (nodeDO.getSortOrder() == null) {
                nodeDO.setSortOrder(i);
            }
            dynamicFormLinkageNodeMapper.insert(nodeDO);
            persistLinkageNodes(formId, version, ruleId, nodeDO.getId(), nodeDto.getChildren(), createBy, now);
        }
    }

    private void deleteAllSchemaSnapshots(String formId, String version) {
        dynamicFormFieldGroupMapper.deletePhysicsByFormIdAndVersion(formId, version);
        dynamicFormFieldMapper.deletePhysicsByFormIdAndVersion(formId, version);
        dynamicFormLinkageNodeMapper.deletePhysicsByFormIdAndVersion(formId, version);
        dynamicFormLinkageRuleMapper.deletePhysicsByFormIdAndVersion(formId, version);
    }

    private void copySnapshot(String formId, String sourceVersion, String targetVersion,
                              String operatorId, LocalDateTime now) {
        // 1. 先整表复制字段（含 props 列）
        dynamicFormFieldMapper.copyVersion(formId, sourceVersion, targetVersion);
        // 2. 复制分组并重写目标版本字段的 group_id 映射
        copyGroupVersion(formId, sourceVersion, targetVersion, operatorId, now);
        // 3. 复制联动规则及树形节点（重写 rule_id / parent_id）
        copyLinkageVersion(formId, sourceVersion, targetVersion, operatorId, now);
    }

    private void copyGroupVersion(String formId, String sourceVersion, String targetVersion,
                                  String operatorId, LocalDateTime now) {
        List<DynamicFormFieldGroupDO> oldGroups = dynamicFormFieldGroupMapper.selectList(
                new LambdaQueryWrapper<DynamicFormFieldGroupDO>()
                        .eq(DynamicFormFieldGroupDO::getFormId, formId)
                        .eq(DynamicFormFieldGroupDO::getVersion, sourceVersion)
                        .orderByAsc(DynamicFormFieldGroupDO::getSort));
        if (CollectionUtils.isEmpty(oldGroups)) {
            return;
        }
        Map<String, String> groupIdMap = new LinkedHashMap<>();
        for (DynamicFormFieldGroupDO oldGroup : oldGroups) {
            String newId = newUuid32();
            groupIdMap.put(oldGroup.getId(), newId);
            DynamicFormFieldGroupDO copy = new DynamicFormFieldGroupDO()
                    .setId(newId)
                    .setFormId(formId)
                    .setVersion(targetVersion)
                    .setName(oldGroup.getName())
                    .setDescription(oldGroup.getDescription())
                    .setSort(oldGroup.getSort())
                    .setCollapsed(oldGroup.getCollapsed())
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(operatorId)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            dynamicFormFieldGroupMapper.insert(copy);
        }
        for (Map.Entry<String, String> entry : groupIdMap.entrySet()) {
            dynamicFormFieldMapper.update(null, new LambdaUpdateWrapper<DynamicFormFieldDO>()
                    .eq(DynamicFormFieldDO::getFormId, formId)
                    .eq(DynamicFormFieldDO::getVersion, targetVersion)
                    .eq(DynamicFormFieldDO::getGroupId, entry.getKey())
                    .set(DynamicFormFieldDO::getGroupId, entry.getValue()));
        }
    }

    private void copyLinkageVersion(String formId, String sourceVersion, String targetVersion,
                                    String operatorId, LocalDateTime now) {
        List<DynamicFormLinkageRuleDO> oldRules = dynamicFormLinkageRuleMapper.selectList(
                new LambdaQueryWrapper<DynamicFormLinkageRuleDO>()
                        .eq(DynamicFormLinkageRuleDO::getFormId, formId)
                        .eq(DynamicFormLinkageRuleDO::getVersion, sourceVersion)
                        .orderByAsc(DynamicFormLinkageRuleDO::getSortOrder));
        if (CollectionUtils.isEmpty(oldRules)) {
            return;
        }
        List<DynamicFormLinkageNodeDO> oldNodes = dynamicFormLinkageNodeMapper.selectList(
                new LambdaQueryWrapper<DynamicFormLinkageNodeDO>()
                        .eq(DynamicFormLinkageNodeDO::getFormId, formId)
                        .eq(DynamicFormLinkageNodeDO::getVersion, sourceVersion)
                        .orderByAsc(DynamicFormLinkageNodeDO::getSortOrder));

        Map<String, String> ruleIdMap = new HashMap<>();
        for (DynamicFormLinkageRuleDO oldRule : oldRules) {
            String newRuleId = newUuid32();
            ruleIdMap.put(oldRule.getId(), newRuleId);
            DynamicFormLinkageRuleDO copy = new DynamicFormLinkageRuleDO()
                    .setId(newRuleId)
                    .setFormId(formId)
                    .setVersion(targetVersion)
                    .setName(oldRule.getName())
                    .setTargetFieldId(oldRule.getTargetFieldId())
                    .setActionType(oldRule.getActionType())
                    .setActionValue(oldRule.getActionValue())
                    .setEnable(oldRule.getEnable())
                    .setSortOrder(oldRule.getSortOrder())
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(operatorId)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            dynamicFormLinkageRuleMapper.insert(copy);
        }

        Map<String, String> nodeIdMap = new HashMap<>();
        for (DynamicFormLinkageNodeDO oldNode : oldNodes) {
            nodeIdMap.put(oldNode.getId(), newUuid32());
        }
        for (DynamicFormLinkageNodeDO oldNode : oldNodes) {
            DynamicFormLinkageNodeDO copy = new DynamicFormLinkageNodeDO()
                    .setId(nodeIdMap.get(oldNode.getId()))
                    .setRuleId(ruleIdMap.get(oldNode.getRuleId()))
                    .setFormId(formId)
                    .setVersion(targetVersion)
                    .setParentId(oldNode.getParentId() == null ? null : nodeIdMap.get(oldNode.getParentId()))
                    .setNodeType(oldNode.getNodeType())
                    .setTriggerFieldId(oldNode.getTriggerFieldId())
                    .setTriggerCondition(oldNode.getTriggerCondition())
                    .setTriggerValue(oldNode.getTriggerValue())
                    .setSortOrder(oldNode.getSortOrder())
                    .setDeleted(FormConstants.DELETED_FALSE)
                    .setCreateBy(operatorId)
                    .setCreateTime(now)
                    .setUpdateTime(now);
            dynamicFormLinkageNodeMapper.insert(copy);
        }
    }

    private DynamicFormVO assembleFormVO(DynamicFormDO form, String version,
                                         Map<String, Object> instanceValues, boolean resolveDefault) {
        PublishedFormSchema schema = resolveSchemaSnapshot(form.getId(), version);
        List<DynamicFormFieldGroupVO> groupVOs = schema.getGroups() == null
                ? List.of()
                : schema.getGroups();
        List<DynamicFormFieldVO> fieldVOs = schema.getFields() == null
                ? List.of()
                : schema.getFields();
        List<DynamicFormLinkageRuleVO> linkageRules = schema.getLinkageRules() == null
                ? List.of()
                : schema.getLinkageRules();

        if (instanceValues != null) {
            for (DynamicFormFieldVO fieldVO : fieldVOs) {
                fieldVO.setValue(instanceValues.get(fieldVO.getFieldId()));
            }
            enrichFieldDisplayValues(fieldVOs, false);
        } else if (resolveDefault) {
            resolveDynamicDefaultsAndEnrich(fieldVOs);
        }

        Map<String, List<DynamicFormFieldVO>> groupFieldMap = fieldVOs.stream()
                .filter(f -> f.getGroupId() != null)
                .collect(Collectors.groupingBy(DynamicFormFieldVO::getGroupId));
        List<DynamicFormFieldVO> ungrouped = fieldVOs.stream()
                .filter(f -> f.getGroupId() == null)
                .toList();

        for (DynamicFormFieldGroupVO groupVO : groupVOs) {
            groupVO.setFields(groupFieldMap.getOrDefault(groupVO.getId(), List.of()));
        }

        return DynamicFormConvert.INSTANCE.toFormVO(form)
                .setGroups(groupVOs)
                .setFields(ungrouped)
                .setLinkageRules(linkageRules);
    }

    private PublishedFormSchema resolveSchemaSnapshot(String formId, String version) {
        if (cacheService != null && StringUtils.hasText(version) && !FormConstants.VERSION_DRAFT.equals(version)) {
            PublishedFormSchema cached = cacheService.getOrLoad(
                    FormConstants.PUBLISHED_FORM_SCHEMA.key(formId, version),
                    PublishedFormSchema.class,
                    FormConstants.PUBLISHED_FORM_SCHEMA.ttl(),
                    () -> {
                        PublishedFormSchema loaded = loadSchemaSnapshot(formId, version);
                        boolean empty = CollectionUtils.isEmpty(loaded.getGroups())
                                && CollectionUtils.isEmpty(loaded.getFields())
                                && CollectionUtils.isEmpty(loaded.getLinkageRules());
                        return empty ? null : loaded;
                    });
            return cached != null ? cached : new PublishedFormSchema();
        }
        return loadSchemaSnapshot(formId, version);
    }

    private PublishedFormSchema loadSchemaSnapshot(String formId, String version) {
        List<DynamicFormFieldGroupVO> groupVOs = dynamicFormFieldGroupMapper.selectList(
                new LambdaQueryWrapper<DynamicFormFieldGroupDO>()
                        .eq(DynamicFormFieldGroupDO::getFormId, formId)
                        .eq(DynamicFormFieldGroupDO::getVersion, version)
                        .orderByAsc(DynamicFormFieldGroupDO::getSort))
                .stream()
                .map(DynamicFormConvert.INSTANCE::toGroupVO)
                .toList();
        List<DynamicFormFieldVO> fieldVOs = loadFieldDOs(formId, version).stream()
                .map(DynamicFormConvert.INSTANCE::toFieldVO)
                .toList();
        List<DynamicFormLinkageRuleVO> linkageRules = loadLinkageRules(formId, version);

        PublishedFormSchema schema = new PublishedFormSchema();
        schema.setGroups(groupVOs);
        schema.setFields(fieldVOs);
        schema.setLinkageRules(linkageRules);
        return schema;
    }

    /**
     * 已发布版本不可变表单结构快照（供 Redis JSON 缓存，不含动态主表头与实例填报值）
     */
    @Data
    public static class PublishedFormSchema {
        private List<DynamicFormFieldGroupVO> groups;
        private List<DynamicFormFieldVO> fields;
        private List<DynamicFormLinkageRuleVO> linkageRules;
    }

    private void resolveDynamicDefaultsAndEnrich(List<DynamicFormFieldVO> fieldVOs) {
        if (CollectionUtils.isEmpty(fieldVOs)) {
            return;
        }
        FormFieldRegistry registry = effectiveRegistry();
        LoginUser loginUser = SecurityUtils.getLoginUserOrNull();
        boolean needOrgTree = fieldVOs.stream().anyMatch(f ->
                f.getType() == DynamicFormFieldType.CUSTOM
                        && (OrgSelectorFieldHandler.CUSTOM_TYPE.equals(f.getCustomType())
                                || OrgUserSelectorFieldHandler.CUSTOM_TYPE.equals(f.getCustomType())));
        OrgTreeVO orgTree = (needOrgTree && orgService != null) ? orgService.getOrgTree() : null;
        FieldDefaultValueContext defaultCtx = new FieldDefaultValueContext(loginUser, orgTree);
        for (DynamicFormFieldVO fieldVO : fieldVOs) {
            AbstractFormFieldHandler<?, ?> handler = registry.findHandler(fieldVO.getType(), fieldVO.getCustomType());
            if (handler != null) {
                Object resolved = handler.resolveDefaultValue(fieldVO, defaultCtx);
                fieldVO.setDefaultValue(resolved);
            }
        }
        enrichFieldDisplayValues(fieldVOs, true);
    }

    private void enrichFieldDisplayValues(List<DynamicFormFieldVO> fieldVOs, boolean fromDefaultValue) {
        if (CollectionUtils.isEmpty(fieldVOs)) {
            return;
        }
        FormFieldRegistry registry = effectiveRegistry();
        // 对依赖外部 DB/Redis 且 batchEnrichDisplay 不依赖单字段 props 的选人/选部门组件按处理器分组合并，消除多字段 N+1
        Map<AbstractFormFieldHandler<?, ?>, List<DynamicFormFieldVO>> batchGroups = new LinkedHashMap<>();
        for (DynamicFormFieldVO fieldVO : fieldVOs) {
            Object raw = fromDefaultValue ? fieldVO.getDefaultValue() : fieldVO.getValue();
            if (raw == null) {
                continue;
            }
            AbstractFormFieldHandler<?, ?> handler = registry.findHandler(fieldVO.getType(), fieldVO.getCustomType());
            if (handler == null) {
                fieldVO.setDisplaySummary(extractFallbackSummary(raw));
                continue;
            }
            if (handler instanceof UserSelectorFieldHandler
                    || handler instanceof OrgSelectorFieldHandler
                    || handler instanceof OrgUserSelectorFieldHandler) {
                batchGroups.computeIfAbsent(handler, k -> new ArrayList<>()).add(fieldVO);
                continue;
            }
            List<Object> enriched = handler.batchEnrichDisplay(fieldVO, Collections.singletonList(raw));
            Object displayVal = CollectionUtils.isEmpty(enriched) ? null : enriched.getFirst();
            fieldVO.setDisplayValue(displayVal);
            fieldVO.setDisplaySummary(handler.formatSummary(fieldVO, raw, displayVal));
        }

        for (Map.Entry<AbstractFormFieldHandler<?, ?>, List<DynamicFormFieldVO>> entry : batchGroups.entrySet()) {
            AbstractFormFieldHandler<?, ?> handler = entry.getKey();
            List<DynamicFormFieldVO> groupFields = entry.getValue();
            List<Object> rawList = new ArrayList<>(groupFields.size());
            for (DynamicFormFieldVO f : groupFields) {
                rawList.add(fromDefaultValue ? f.getDefaultValue() : f.getValue());
            }
            List<Object> enriched = handler.batchEnrichDisplay(groupFields.getFirst(), rawList);
            for (int i = 0; i < groupFields.size(); i++) {
                DynamicFormFieldVO f = groupFields.get(i);
                Object displayVal = (enriched != null && i < enriched.size()) ? enriched.get(i) : null;
                f.setDisplayValue(displayVal);
                f.setDisplaySummary(handler.formatSummary(f, rawList.get(i), displayVal));
            }
        }
    }

    /**
     * 当自定义字段处理器未注册（例如历史表单包含未注册的 customType）时，提取安全轻量摘要供降级只读展示
     */
    private String extractFallbackSummary(Object raw) {
        if (raw instanceof Map<?, ?> map) {
            for (String key : List.of("companyName", "name", "title", "label")) {
                Object val = map.get(key);
                if (val != null && StringUtils.hasText(val.toString())) {
                    return val.toString().trim();
                }
            }
            Object itemCount = map.get("itemCount");
            Object totalAmount = map.get("totalAmount");
            if (itemCount != null && totalAmount != null) {
                return "共 " + itemCount + " 项 · 合计 " + totalAmount;
            }
        } else if (raw instanceof String s && StringUtils.hasText(s)) {
            return s.trim();
        } else if (raw instanceof Number || raw instanceof Boolean) {
            return String.valueOf(raw);
        }
        return null;
    }

    private void normalizeIncomingData(List<DynamicFormFieldDO> fields, Map<String, Object> incomingData) {
        if (CollectionUtils.isEmpty(fields) || CollectionUtils.isEmpty(incomingData)) {
            return;
        }
        FormFieldRegistry registry = effectiveRegistry();
        for (DynamicFormFieldDO field : fields) {
            if (!incomingData.containsKey(field.getFieldId())) {
                continue;
            }
            AbstractFormFieldHandler<?, ?> handler = registry.findHandler(field.getType(), field.getCustomType());
            if (handler != null) {
                Object normalized = handler.normalizeValue(field, incomingData.get(field.getFieldId()));
                incomingData.put(field.getFieldId(), normalized);
            }
        }
    }

    private DynamicFormFieldDO findFieldDO(String formId, String version, String fieldId) {
        return dynamicFormFieldMapper.selectOne(
                new LambdaQueryWrapper<DynamicFormFieldDO>()
                        .eq(DynamicFormFieldDO::getFormId, formId)
                        .eq(DynamicFormFieldDO::getVersion, version)
                        .eq(DynamicFormFieldDO::getFieldId, fieldId)
                        .last("LIMIT 1"));
    }

    private FormFieldRegistry effectiveRegistry() {
        return formFieldRegistry != null ? formFieldRegistry : FormFieldRegistry.defaultBasicRegistry();
    }

    private List<DynamicFormFieldDO> loadFieldDOs(String formId, String version) {
        return dynamicFormFieldMapper.selectList(
                new LambdaQueryWrapper<DynamicFormFieldDO>()
                        .eq(DynamicFormFieldDO::getFormId, formId)
                        .eq(DynamicFormFieldDO::getVersion, version)
                        .orderByAsc(DynamicFormFieldDO::getSort));
    }

    private List<DynamicFormLinkageRuleVO> loadLinkageRules(String formId, String version) {
        List<DynamicFormLinkageRuleDO> ruleDOs = dynamicFormLinkageRuleMapper.selectList(
                new LambdaQueryWrapper<DynamicFormLinkageRuleDO>()
                        .eq(DynamicFormLinkageRuleDO::getFormId, formId)
                        .eq(DynamicFormLinkageRuleDO::getVersion, version)
                        .orderByAsc(DynamicFormLinkageRuleDO::getSortOrder));
        if (CollectionUtils.isEmpty(ruleDOs)) {
            return List.of();
        }
        List<DynamicFormLinkageNodeVO> allNodes = dynamicFormLinkageNodeMapper.selectList(
                new LambdaQueryWrapper<DynamicFormLinkageNodeDO>()
                        .eq(DynamicFormLinkageNodeDO::getFormId, formId)
                        .eq(DynamicFormLinkageNodeDO::getVersion, version)
                        .orderByAsc(DynamicFormLinkageNodeDO::getSortOrder))
                .stream()
                .map(DynamicFormConvert.INSTANCE::toNodeVO)
                .toList();

        Map<String, List<DynamicFormLinkageNodeVO>> childrenMap = allNodes.stream()
                .filter(n -> n.getParentId() != null)
                .collect(Collectors.groupingBy(DynamicFormLinkageNodeVO::getParentId));
        Map<String, List<DynamicFormLinkageNodeVO>> ruleNodeMap = allNodes.stream()
                .collect(Collectors.groupingBy(DynamicFormLinkageNodeVO::getRuleId));

        List<DynamicFormLinkageRuleVO> result = new ArrayList<>(ruleDOs.size());
        for (DynamicFormLinkageRuleDO ruleDO : ruleDOs) {
            List<DynamicFormLinkageNodeVO> ruleNodes = ruleNodeMap.getOrDefault(ruleDO.getId(), List.of());
            List<DynamicFormLinkageNodeVO> roots = ruleNodes.stream()
                    .filter(n -> n.getParentId() == null)
                    .sorted(Comparator.comparing(DynamicFormLinkageNodeVO::getSortOrder,
                            Comparator.nullsLast(Integer::compareTo)))
                    .toList();
            for (DynamicFormLinkageNodeVO root : roots) {
                assembleLinkageTree(root, childrenMap);
            }
            result.add(DynamicFormConvert.INSTANCE.toRuleVO(ruleDO).setConditionTree(roots));
        }
        return result;
    }

    private void assembleLinkageTree(DynamicFormLinkageNodeVO node,
                                     Map<String, List<DynamicFormLinkageNodeVO>> childrenMap) {
        List<DynamicFormLinkageNodeVO> children = childrenMap.get(node.getId());
        if (CollectionUtils.isEmpty(children)) {
            return;
        }
        List<DynamicFormLinkageNodeVO> sorted = children.stream()
                .sorted(Comparator.comparing(DynamicFormLinkageNodeVO::getSortOrder,
                        Comparator.nullsLast(Integer::compareTo)))
                .toList();
        node.setChildren(sorted);
        for (DynamicFormLinkageNodeVO child : sorted) {
            assembleLinkageTree(child, childrenMap);
        }
    }

    private void syncFieldInstances(String formInstanceId, String version,
                                    List<DynamicFormFieldDO> fields,
                                    Map<String, Object> data, boolean overwriteAll,
                                    String userId, LocalDateTime now) {
        List<DynamicFormFieldInstanceDO> existingList = dynamicFormFieldInstanceMapper.selectList(
                new LambdaQueryWrapper<DynamicFormFieldInstanceDO>()
                        .eq(DynamicFormFieldInstanceDO::getFormInstanceId, formInstanceId));
        Map<String, DynamicFormFieldInstanceDO> existMap = existingList.stream()
                .collect(Collectors.toMap(
                        DynamicFormFieldInstanceDO::getFormFieldId,
                        Function.identity(),
                        (a, b) -> a));

        for (DynamicFormFieldDO field : fields) {
            DynamicFormFieldInstanceDO exist = existMap.get(field.getId());
            if (exist == null) {
                DynamicFormFieldInstanceDO created = new DynamicFormFieldInstanceDO()
                        .setFormFieldId(field.getId())
                        .setFormInstanceId(formInstanceId)
                        .setVersion(version)
                        .setDeleted(FormConstants.DELETED_FALSE)
                        .setCreateBy(userId)
                        .setCreateTime(now)
                        .setUpdateTime(now);
                if (overwriteAll || data.containsKey(field.getFieldId())) {
                    created.setVal(data.get(field.getFieldId()));
                }
                dynamicFormFieldInstanceMapper.insert(created);
            } else {
                exist.setUpdateTime(now);
                if (overwriteAll || data.containsKey(field.getFieldId())) {
                    exist.setVal(data.get(field.getFieldId()));
                }
                dynamicFormFieldInstanceMapper.updateById(exist);
            }
        }
    }

    private void trimUnknownKeys(List<DynamicFormFieldDO> fields, Map<String, Object> data) {
        Set<String> validFieldIds = fields.stream()
                .map(DynamicFormFieldDO::getFieldId)
                .collect(Collectors.toSet());
        data.keySet().retainAll(validFieldIds);
    }

    private void fillCreateByNames(List<DynamicFormVO> records) {
        if (CollectionUtils.isEmpty(records)) {
            return;
        }
        List<Integer> userIds = records.stream()
                .map(DynamicFormVO::getCreateBy)
                .filter(StringUtils::hasText)
                .map(DynamicFormServiceImpl::tryParseUserId)
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        if (userIds.isEmpty()) {
            return;
        }
        Map<Integer, String> nameMap = userService.getDisplayNamesByIds(userIds);
        if (CollectionUtils.isEmpty(nameMap)) {
            return;
        }
        for (DynamicFormVO vo : records) {
            if (StringUtils.hasText(vo.getCreateBy())) {
                Integer uid = tryParseUserId(vo.getCreateBy());
                if (uid != null) {
                    vo.setCreateByName(nameMap.get(uid));
                }
            }
        }
    }

    private static String currentUserId() {
        LoginUser user = SecurityUtils.getLoginUser();
        return String.valueOf(user.getUserId());
    }

    private static void requireOwnerOrAdmin(String ownerUserId, String deniedMessage) {
        LoginUser loginUser = SecurityUtils.getLoginUser();
        boolean isOwner = String.valueOf(loginUser.getUserId()).equals(ownerUserId);
        if (!loginUser.isAdmin() && !isOwner) {
            throw new BaseBusinessException(HttpResultStatus.FORBIDDEN, deniedMessage);
        }
    }

    private static int parseVersionNumber(String version) {
        try {
            return Integer.parseInt(version);
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static Integer tryParseUserId(String raw) {
        try {
            return Integer.valueOf(raw.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String newUuid32() {
        return UUID.randomUUID().toString().replace("-", "");
    }

}

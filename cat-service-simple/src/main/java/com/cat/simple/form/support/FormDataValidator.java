package com.cat.simple.form.support;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.exception.FormValidationException;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 动态表单提交数据运行时校验器（无状态纯逻辑）。
 * <p>
 * 负责未知字段裁剪、调用各字段处理器标准化清洗入库值、结合 {@link LinkageEngine} 计算联动状态
 * （自动跳过被隐藏或禁用的字段并应用必填/正则覆写），跨字段全量收集校验错误并按字段定义顺序抛出 {@link FormValidationException}。
 */
public final class FormDataValidator {

    private FormDataValidator() {
    }

    /**
     * 校验提交的表单数据（默认基础注册表重载，保持向后兼容）
     */
    public static void validate(List<DynamicFormFieldDO> fields,
                                Map<String, Object> data,
                                List<DynamicFormLinkageRuleVO> rules) {
        validate(fields, data, rules, FormFieldRegistry.defaultBasicRegistry(), null);
    }

    /**
     * 校验提交的表单数据，标准化字段值并裁剪不属于当前表单版本的未知字段键；
     * 若存在任意字段校验不通过，按字段顺序全量收集后抛出 {@link FormValidationException}
     */
    public static void validate(List<DynamicFormFieldDO> fields,
                                Map<String, Object> data,
                                List<DynamicFormLinkageRuleVO> rules,
                                FormFieldRegistry registry,
                                LoginUser loginUser) {
        FormFieldRegistry effectiveRegistry = registry == null ? FormFieldRegistry.defaultBasicRegistry() : registry;

        if (data != null) {
            Set<String> fieldIds = fields.stream()
                    .map(DynamicFormFieldDO::getFieldId)
                    .collect(Collectors.toSet());
            data.keySet().retainAll(fieldIds);
        }

        Map<String, Object> workingData = data == null ? Collections.emptyMap() : new HashMap<>(data);
        Map<String, String> normalizeErrors = new LinkedHashMap<>();

        // 1. 先执行字段标准化清洗（某字段格式非法时先记录，不阻断其余字段清洗与联动评估）
        for (DynamicFormFieldDO field : fields) {
            String fieldId = field.getFieldId();
            if (!workingData.containsKey(fieldId)) {
                continue;
            }
            AbstractFormFieldHandler<?, ?> handler = effectiveRegistry.getRequiredHandler(
                    field.getType(), field.getCustomType());
            try {
                Object normalized = handler.normalizeValue(field, workingData.get(fieldId));
                workingData.put(fieldId, normalized);
                if (data != null) {
                    data.put(fieldId, normalized);
                }
            } catch (BaseBusinessException ex) {
                normalizeErrors.put(fieldId, ex.getMessage());
            }
        }

        // 2. 基于已成功标准化的字段数据计算联动效果（跳过标准化阶段本身已格式非法的脏字段）
        Map<String, Object> linkageData = workingData;
        if (!normalizeErrors.isEmpty() && !workingData.isEmpty()) {
            linkageData = new HashMap<>(workingData);
            for (String badFieldId : normalizeErrors.keySet()) {
                linkageData.remove(badFieldId);
            }
        }
        Map<String, LinkageEngine.FieldEffect> effects = LinkageEngine.evalFieldEffects(
                rules, linkageData, fields, effectiveRegistry);

        // 3. 按字段定义顺序全量收集所有可见且未禁用字段的校验错误（单字段首错即止）
        Map<String, String> fieldErrors = new LinkedHashMap<>();
        for (DynamicFormFieldDO field : fields) {
            String fieldId = field.getFieldId();
            LinkageEngine.FieldEffect effect = effects.get(fieldId);
            if (effect != null && (!effect.visible() || effect.disabled())) {
                continue;
            }
            if (normalizeErrors.containsKey(fieldId)) {
                fieldErrors.put(fieldId, normalizeErrors.get(fieldId));
                continue;
            }
            Object value = workingData.get(fieldId);
            boolean required = effect != null && effect.requiredOverride() != null
                    ? effect.requiredOverride()
                    : FormConstants.REQUIRED_TRUE.equals(field.getRequired());

            AbstractFormFieldHandler<?, ?> handler = effectiveRegistry.getRequiredHandler(
                    field.getType(), field.getCustomType());
            try {
                handler.validateValue(field, value, new FieldValidationContext(required, effect, loginUser));
            } catch (BaseBusinessException ex) {
                fieldErrors.putIfAbsent(fieldId, ex.getMessage());
            }
        }

        if (!fieldErrors.isEmpty()) {
            throw new FormValidationException(fieldErrors);
        }
    }

}

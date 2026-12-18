package com.cat.simple.form.support;

import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.constant.FormConstants;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FormFieldRegistry;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormLinkageRuleVO;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 动态表单提交数据运行时校验器（无状态纯逻辑）。
 * <p>
 * 负责未知字段裁剪、调用各字段处理器标准化清洗入库值、结合 {@link LinkageEngine} 计算联动状态
 * （自动跳过被隐藏或禁用的字段并应用必填/正则覆写），最后委托各 {@link AbstractFormFieldHandler} 执行校验。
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
     * 校验提交的表单数据，标准化字段值并裁剪不属于当前表单版本的未知字段键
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
        // 1. 先执行字段标准化清洗（对于仅包含在提交 Map 中的字段同步回写清洗值）
        for (DynamicFormFieldDO field : fields) {
            if (!workingData.containsKey(field.getFieldId())) {
                continue;
            }
            AbstractFormFieldHandler<?, ?> handler = effectiveRegistry.getRequiredHandler(
                    field.getType(), field.getCustomType());
            Object normalized = handler.normalizeValue(field, workingData.get(field.getFieldId()));
            workingData.put(field.getFieldId(), normalized);
            if (data != null) {
                data.put(field.getFieldId(), normalized);
            }
        }

        // 2. 基于标准化数据计算联动效果
        Map<String, LinkageEngine.FieldEffect> effects = LinkageEngine.evalFieldEffects(
                rules, workingData, fields, effectiveRegistry);

        // 3. 逐字段执行运行时校验
        for (DynamicFormFieldDO field : fields) {
            Object value = workingData.get(field.getFieldId());
            LinkageEngine.FieldEffect effect = effects.get(field.getFieldId());
            if (effect != null && (!effect.visible() || effect.disabled())) {
                continue;
            }
            boolean required = effect != null && effect.requiredOverride() != null
                    ? effect.requiredOverride()
                    : FormConstants.REQUIRED_TRUE.equals(field.getRequired());

            AbstractFormFieldHandler<?, ?> handler = effectiveRegistry.getRequiredHandler(
                    field.getType(), field.getCustomType());
            handler.validateValue(field, value, new FieldValidationContext(required, effect, loginUser));
        }
    }

}

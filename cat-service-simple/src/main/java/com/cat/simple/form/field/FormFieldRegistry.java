package com.cat.simple.form.field;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.field.basic.CascaderFieldHandler;
import com.cat.simple.form.field.basic.CheckboxFieldHandler;
import com.cat.simple.form.field.basic.ColorFieldHandler;
import com.cat.simple.form.field.basic.DateFieldHandler;
import com.cat.simple.form.field.basic.DateRangeFieldHandler;
import com.cat.simple.form.field.basic.DateTimeFieldHandler;
import com.cat.simple.form.field.basic.InputFieldHandler;
import com.cat.simple.form.field.basic.MultiCascaderFieldHandler;
import com.cat.simple.form.field.basic.MultiSelectFieldHandler;
import com.cat.simple.form.field.basic.NumberFieldHandler;
import com.cat.simple.form.field.basic.RadioFieldHandler;
import com.cat.simple.form.field.basic.RateFieldHandler;
import com.cat.simple.form.field.basic.SelectFieldHandler;
import com.cat.simple.form.field.basic.SliderFieldHandler;
import com.cat.simple.form.field.basic.SwitchFieldHandler;
import com.cat.simple.form.field.basic.TableFieldHandler;
import com.cat.simple.form.field.basic.TextareaFieldHandler;
import com.cat.simple.form.field.basic.TimeFieldHandler;
import com.cat.simple.form.field.basic.UploadFieldHandler;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 动态表单字段处理器注册中心（支持 {@code type} + {@code customType} 两级分发）
 */
@Component
public class FormFieldRegistry {

    private static volatile FormFieldRegistry defaultBasicInstance;

    private final Map<DynamicFormFieldType, AbstractFormFieldHandler<?, ?>> basicHandlers =
            new EnumMap<>(DynamicFormFieldType.class);
    private final Map<String, AbstractCustomFieldHandler<?, ?>> customHandlers = new LinkedHashMap<>();

    @Autowired
    public FormFieldRegistry(List<AbstractFormFieldHandler<?, ?>> handlers) {
        if (CollectionUtils.isEmpty(handlers)) {
            return;
        }
        for (AbstractFormFieldHandler<?, ?> handler : handlers) {
            register(handler);
        }
    }

    /**
     * 获取仅含 19 种基础字段处理器的默认注册表（供无 Spring 上下文的静态工具与纯单测兜底）
     */
    public static FormFieldRegistry defaultBasicRegistry() {
        if (defaultBasicInstance == null) {
            synchronized (FormFieldRegistry.class) {
                if (defaultBasicInstance == null) {
                    defaultBasicInstance = new FormFieldRegistry(List.of(
                            new InputFieldHandler(),
                            new NumberFieldHandler(),
                            new SelectFieldHandler(),
                            new MultiSelectFieldHandler(),
                            new RadioFieldHandler(),
                            new CheckboxFieldHandler(),
                            new DateFieldHandler(),
                            new DateTimeFieldHandler(),
                            new TimeFieldHandler(),
                            new SwitchFieldHandler(),
                            new TextareaFieldHandler(),
                            new UploadFieldHandler(),
                            new RateFieldHandler(),
                            new SliderFieldHandler(),
                            new ColorFieldHandler(),
                            new CascaderFieldHandler(),
                            new MultiCascaderFieldHandler(),
                            new DateRangeFieldHandler(),
                            new TableFieldHandler()
                    ));
                }
            }
        }
        return defaultBasicInstance;
    }

    private void register(AbstractFormFieldHandler<?, ?> handler) {
        if (handler == null || handler.fieldType() == null) {
            return;
        }
        if (handler.fieldType() == DynamicFormFieldType.CUSTOM) {
            if (!(handler instanceof AbstractCustomFieldHandler<?, ?> customHandler)) {
                throw new IllegalStateException("CUSTOM 字段处理器必须继承 AbstractCustomFieldHandler: "
                        + handler.getClass().getName());
            }
            String key = normalizeCustomType(customHandler.customType());
            if (!StringUtils.hasText(key)) {
                throw new IllegalStateException("自定义字段 customType 不能为空: " + handler.getClass().getName());
            }
            if (customHandlers.containsKey(key)) {
                throw new IllegalStateException("重复注册自定义字段 customType: " + key);
            }
            customHandlers.put(key, customHandler);
        } else {
            if (basicHandlers.containsKey(handler.fieldType())) {
                throw new IllegalStateException("重复注册基础字段类型: " + handler.fieldType());
            }
            basicHandlers.put(handler.fieldType(), handler);
        }
    }

    /**
     * 按两级标识查找处理器（不存在时返回 {@code null}）
     */
    public AbstractFormFieldHandler<?, ?> findHandler(DynamicFormFieldType type, String customType) {
        if (type == null) {
            return null;
        }
        if (type == DynamicFormFieldType.CUSTOM) {
            String key = normalizeCustomType(customType);
            return StringUtils.hasText(key) ? customHandlers.get(key) : null;
        }
        return basicHandlers.get(type);
    }

    /**
     * 按两级标识查找处理器（不存在时抛出业务异常）
     */
    public AbstractFormFieldHandler<?, ?> getRequiredHandler(DynamicFormFieldType type, String customType) {
        if (type == null) {
            throw new BaseBusinessException("字段类型无效: null");
        }
        if (type == DynamicFormFieldType.CUSTOM) {
            if (!StringUtils.hasText(customType)) {
                throw new BaseBusinessException("自定义字段 customType 不能为空");
            }
            AbstractCustomFieldHandler<?, ?> handler = customHandlers.get(normalizeCustomType(customType));
            if (handler == null) {
                throw new BaseBusinessException("不支持的自定义字段类型: " + customType);
            }
            return handler;
        }
        AbstractFormFieldHandler<?, ?> handler = basicHandlers.get(type);
        if (handler == null) {
            throw new BaseBusinessException("不支持的字段类型: " + type);
        }
        return handler;
    }

    /**
     * 按二级标识查找自定义字段处理器（不存在时抛出业务异常）
     */
    public AbstractCustomFieldHandler<?, ?> getRequiredCustomHandler(String customType) {
        if (!StringUtils.hasText(customType)) {
            throw new BaseBusinessException("自定义字段类型 customType 不能为空");
        }
        AbstractCustomFieldHandler<?, ?> handler = customHandlers.get(normalizeCustomType(customType));
        if (handler == null) {
            throw new BaseBusinessException("不支持的自定义字段类型: " + customType);
        }
        return handler;
    }

    /**
     * 返回所有已注册字段的元数据描述列表（19 种基础字段按枚举序在前，自定义字段按注册序在后）
     */
    public List<FieldTypeDescriptor> listDescriptors() {
        List<FieldTypeDescriptor> result = new ArrayList<>(basicHandlers.size() + customHandlers.size());
        for (DynamicFormFieldType type : DynamicFormFieldType.values()) {
            if (type == DynamicFormFieldType.CUSTOM) {
                continue;
            }
            AbstractFormFieldHandler<?, ?> handler = basicHandlers.get(type);
            if (handler != null) {
                result.add(handler.descriptor());
            }
        }
        for (AbstractCustomFieldHandler<?, ?> customHandler : customHandlers.values()) {
            result.add(customHandler.descriptor());
        }
        return result;
    }

    /**
     * 规范化自定义字段二级类型编码
     */
    public static String normalizeCustomType(String customType) {
        return StringUtils.hasText(customType) ? customType.trim().toUpperCase(Locale.ROOT) : null;
    }

    /**
     * 拆分条件路径（兼容 {@code fieldId} 与 {@code fieldId.subKey}）
     */
    public static FieldPath splitFieldPath(String rawPath) {
        if (!StringUtils.hasText(rawPath)) {
            return new FieldPath("", "");
        }
        String trimmed = rawPath.trim();
        int dotIdx = trimmed.indexOf('.');
        if (dotIdx < 0) {
            return new FieldPath(trimmed, "");
        }
        return new FieldPath(trimmed.substring(0, dotIdx), trimmed.substring(dotIdx + 1));
    }

    /**
     * 拆分后的字段条件路径
     *
     * @param rootFieldId 根字段 {@code fieldId}
     * @param subKey      子维度键（无子维度为空串）
     */
    public record FieldPath(String rootFieldId, String subKey) {
    }

}

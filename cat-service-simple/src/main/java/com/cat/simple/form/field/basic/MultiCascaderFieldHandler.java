package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * 多选级联字段（{@code MULTICASCADER}）处理器
 */
@Component
public class MultiCascaderFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.MULTICASCADER;
    }

    @Override
    public String label() {
        return "级联多选";
    }

    @Override
    public boolean supportsOptionSource() {
        return true;
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.CASCADER_MULTI_PATH;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return BasicFieldValidationSupport.OPTION_LINKAGE_ACTIONS;
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        if (BasicFieldValidationSupport.isApiOptionSource(field.getOptionSource())) {
            BasicFieldValidationSupport.validateApiOptionValueStructure(title, fieldType(), field.getDefaultValue(), true);
        } else {
            if (CollectionUtils.isEmpty(field.getOptions())) {
                throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
            }
            BasicFieldValidationSupport.validateCascaderOptions(field.getOptions(), title, 0);
            if (field.getDefaultValue() != null) {
                for (Object item : extractList(field.getDefaultValue())) {
                    if (item instanceof List<?> path) {
                        BasicFieldValidationSupport.validateCascaderPath(field.getOptions(), path, title);
                    } else {
                        throw new BaseBusinessException("字段 \"" + title + "\" 默认值格式错误，应为路径数组的数组");
                    }
                }
            }
        }
        BasicFieldValidationSupport.validateCascaderProps(title, field.getProps());
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        if (value != null && !(value instanceof List<?>)) {
            throw new BaseBusinessException(title + " 值格式错误，应为二维路径数组");
        }
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (arr.isEmpty()) {
            return;
        }
        BasicFieldValidationSupport.validateSelectionBounds(title, arr.size(), field.getMin(), field.getMax());
        if (BasicFieldValidationSupport.isApiOptionSource(field.getOptionSource())) {
            BasicFieldValidationSupport.validateApiOptionValueStructure(title, fieldType(), value, false);
            return;
        }
        for (Object item : arr) {
            if (item instanceof List<?> path) {
                BasicFieldValidationSupport.validateCascaderPath(field.getOptions(), path, title);
            } else {
                throw new BaseBusinessException(title + " 值格式错误，每条选中项应为路径数组");
            }
        }
    }

}

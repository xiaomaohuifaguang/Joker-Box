package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.util.CollectionUtils;

import java.util.List;

/**
 * 单选选项类基础字段公共基类（{@code SELECT} / {@code RADIO}）
 */
abstract class AbstractSingleOptionFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public boolean supportsOptionSource() {
        return true;
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.OPTION_SINGLE;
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
            return;
        }
        if (CollectionUtils.isEmpty(field.getOptions())) {
            throw new BaseBusinessException("字段 \"" + title + "\" 缺少选项");
        }
        BasicFieldValidationSupport.validateOptions(field.getOptions(), title);
        if (hasText(field.getDefaultValue())) {
            String dv = field.getDefaultValue().toString();
            boolean match = field.getOptions().stream().anyMatch(o -> dv.equals(o.getValue()));
            if (!match) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值不在选项列表中");
            }
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String strVal = BasicFieldValidationSupport.validateScalarCommonBeforeFormat(field, value, ctx);
        if (strVal == null) {
            return;
        }
        String title = field.getTitle();
        if (BasicFieldValidationSupport.isApiOptionSource(field.getOptionSource())) {
            BasicFieldValidationSupport.validateApiOptionValueStructure(title, fieldType(), value, false);
        } else if (!BasicFieldValidationSupport.extractOptionValues(field.getOptions()).contains(strVal)) {
            throw new BaseBusinessException(title + " 选项值无效: " + strVal);
        }
        BasicFieldValidationSupport.validateScalarLengthAndPattern(field, strVal, ctx);
    }

}

package com.cat.simple.form.field.basic;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractFormFieldHandler;
import com.cat.simple.form.field.FieldOperatorConstants;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 文件上传字段（{@code UPLOAD}）处理器
 */
@Component
public class UploadFieldHandler extends AbstractFormFieldHandler<Void, Object> {

    @Override
    public DynamicFormFieldType fieldType() {
        return DynamicFormFieldType.UPLOAD;
    }

    @Override
    public String label() {
        return "文件上传";
    }

    @Override
    protected FieldValueType defaultValueType() {
        return FieldValueType.FILE_LIST;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return FieldOperatorConstants.COMMON_LINKAGE_ACTIONS;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(new ComparableDimension(
                "",
                label(),
                FieldValueType.FILE_LIST,
                FieldOperatorConstants.LEGACY_STANDARD_OPERATORS
        ));
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        if (field.getMaxLength() != null && field.getMaxLength() < 1) {
            throw new BaseBusinessException("字段 \"" + field.getTitle() + "\" 最多上传数量不能小于1");
        }
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        List<?> arr = extractList(value);
        if (ctx.required() && arr.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (arr.isEmpty()) {
            return;
        }
        if (field.getMinLength() != null && arr.size() < field.getMinLength()) {
            throw new BaseBusinessException(title + " 至少上传 " + field.getMinLength() + " 个文件");
        }
        if (field.getMaxLength() != null && arr.size() > field.getMaxLength()) {
            throw new BaseBusinessException(title + " 最多上传 " + field.getMaxLength() + " 个文件");
        }
    }

}

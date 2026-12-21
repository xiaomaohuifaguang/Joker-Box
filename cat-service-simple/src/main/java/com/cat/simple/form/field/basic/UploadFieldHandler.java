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
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 文件上传字段（{@code UPLOAD}）处理器
 * <p>
 * 兼容前端单文件 {@code FileInfo} 对象（{@code max == 1}）、多文件 {@code FileInfo[]} 数组（{@code max > 1}）
 * 以及历史兼容的单/多非空字符串文件标识，并执行逐项非空与数量上下限校验（同时兼容 {@code max} 与 {@code maxLength}）。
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
        String title = field.getTitle();
        if (field.getMaxLength() != null && field.getMaxLength() < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最多上传数量不能小于1");
        }
        if (field.getMax() != null && field.getMax() < 1) {
            throw new BaseBusinessException("字段 \"" + title + "\" 最多上传数量不能小于1");
        }
        validateCountRange(title, field.getMinLength(), field.getMaxLength(), "上传数量");
        validateCountRange(title, field.getMin(), field.getMax(), "上传数量");
    }

    @Override
    public boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        if (value instanceof String s) {
            return !StringUtils.hasText(s);
        }
        if (value instanceof List<?> list) {
            return list.isEmpty();
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty();
        }
        return false;
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        List<?> items = normalizeItemsForValidation(title, value);
        if (ctx.required() && items.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (items.isEmpty()) {
            return;
        }

        // 逐项校验文件对象 id 非空或字符串非空，拒绝 [null, ""] / {} / { id: "" } 凑数
        for (int i = 0; i < items.size(); i++) {
            validateUploadItem(title, items.get(i), i + 1);
        }

        Integer minCount = resolveMinCount(field);
        if (minCount != null && items.size() < minCount) {
            throw new BaseBusinessException(title + " 至少上传 " + minCount + " 个文件");
        }
        Integer maxCount = resolveMaxCount(field);
        if (maxCount != null && items.size() > maxCount) {
            throw new BaseBusinessException(title + " 最多上传 " + maxCount + " 个文件");
        }
    }

    private static List<?> normalizeItemsForValidation(String title, Object value) {
        if (value == null) {
            return Collections.emptyList();
        }
        if (value instanceof List<?> list) {
            return list;
        }
        if (value instanceof Map<?, ?> map) {
            return map.isEmpty() ? Collections.emptyList() : Collections.singletonList(map);
        }
        if (value instanceof String s) {
            return StringUtils.hasText(s) ? Collections.singletonList(s) : Collections.emptyList();
        }
        throw new BaseBusinessException(title + " 上传文件值格式不正确");
    }

    private static void validateUploadItem(String title, Object item, int index) {
        if (item == null) {
            throw new BaseBusinessException(title + " 第 " + index + " 个文件信息不能为空");
        }
        if (item instanceof Map<?, ?> map) {
            Object id = map.get("id");
            if (id == null || !StringUtils.hasText(String.valueOf(id))) {
                throw new BaseBusinessException(title + " 第 " + index + " 个文件缺少有效文件标识 id");
            }
            return;
        }
        if (item instanceof String s) {
            if (!StringUtils.hasText(s)) {
                throw new BaseBusinessException(title + " 第 " + index + " 个文件标识不能为空");
            }
            return;
        }
        throw new BaseBusinessException(title + " 第 " + index + " 个文件信息格式不正确");
    }

    private static Integer resolveMinCount(DynamicFormFieldDO field) {
        if (field.getMinLength() != null && field.getMin() != null) {
            return Math.max(field.getMinLength(), field.getMin());
        }
        return field.getMinLength() != null ? field.getMinLength() : field.getMin();
    }

    private static Integer resolveMaxCount(DynamicFormFieldDO field) {
        if (field.getMax() != null && field.getMaxLength() != null) {
            return Math.min(field.getMax(), field.getMaxLength());
        }
        return field.getMax() != null ? field.getMax() : field.getMaxLength();
    }

}

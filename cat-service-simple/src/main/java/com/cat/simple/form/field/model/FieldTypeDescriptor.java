package com.cat.simple.form.field.model;

import com.cat.simple.form.enums.DynamicFormFieldType;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * 动态表单字段类型元数据描述符（供 {@code GET /dynamicForm/fieldTypes} 下发给前端设计器与条件编辑器）
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单字段类型元数据")
public record FieldTypeDescriptor(
        @Schema(description = "一级字段类型枚举") DynamicFormFieldType type,
        @Schema(description = "自定义字段二级类型编码（基础字段为 null）") String customType,
        @Schema(description = "分类：BASIC / CUSTOM") String category,
        @Schema(description = "字段中文名称") String label,
        @Schema(description = "默认扩展配置 props") Map<String, Object> defaultProps,
        @Schema(description = "作为联动目标字段时支持的动作类型") List<DynamicFormLinkageActionType> supportedLinkageActions,
        @Schema(description = "可参与联动与网关条件比较的维度列表") List<ComparableDimension> comparableDimensions
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

}

package com.cat.simple.form.field.model;

import com.cat.simple.form.model.schema.DynamicFormOption;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段可比较维度描述
 *
 * @param subKey    子维度路径（空串表示比较字段整体，非空如 {@code orgIds} / {@code totalAmount} 表示复合字段子维度）
 * @param label     维度中文标签
 * @param valueType 维度值类型（指导前端条件目标值输入控件路由）
 * @param operators 该维度支持的条件运算符有序列表
 * @param options   可选固定枚举候选项（非枚举维度为 {@code null}，供前端条件配置器与规则摘要零硬编码渲染）
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "字段可比较维度描述")
public record ComparableDimension(
        @Schema(description = "子维度键（空串表示整体）") String subKey,
        @Schema(description = "维度标签") String label,
        @Schema(description = "维度值类型") FieldValueType valueType,
        @Schema(description = "支持的运算符列表") List<String> operators,
        @Schema(description = "可选固定枚举候选项列表") List<DynamicFormOption> options
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 无固定枚举选项的 4 参向后兼容构造器
     */
    public ComparableDimension(String subKey, String label, FieldValueType valueType, List<String> operators) {
        this(subKey, label, valueType, operators, null);
    }

}

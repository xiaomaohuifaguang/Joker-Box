package com.cat.simple.form.field.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段可比较维度描述
 *
 * @param subKey    子维度路径（空串表示比较字段整体，非空如 {@code orgIds} / {@code userIds} 表示复合字段子维度）
 * @param label     维度中文标签
 * @param valueType 维度值类型（指导前端条件目标值输入控件路由）
 * @param operators 该维度支持的条件运算符有序列表
 */
@Schema(description = "字段可比较维度描述")
public record ComparableDimension(
        @Schema(description = "子维度键（空串表示整体）") String subKey,
        @Schema(description = "维度标签") String label,
        @Schema(description = "维度值类型") FieldValueType valueType,
        @Schema(description = "支持的运算符列表") List<String> operators
) implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

}

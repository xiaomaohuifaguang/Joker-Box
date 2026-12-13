package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单联动条件树节点入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "动态表单联动条件节点入参")
public class DynamicFormLinkageNodeDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点类型：AND / OR / CONDITION")
    private String nodeType;

    @Schema(description = "触发字段 fieldId（仅 CONDITION 有效）")
    private String triggerFieldId;

    @Schema(description = "条件运算符（EQ/NE/GT/LT/GE/LE/IN/NOT_IN/EMPTY/NOT_EMPTY/REGEX）")
    private String triggerCondition;

    @Schema(description = "触发值（仅 CONDITION 有效）")
    private Object triggerValue;

    @Schema(description = "排序")
    private Integer sortOrder;

    @Schema(description = "子节点列表")
    private List<DynamicFormLinkageNodeDTO> children;

}

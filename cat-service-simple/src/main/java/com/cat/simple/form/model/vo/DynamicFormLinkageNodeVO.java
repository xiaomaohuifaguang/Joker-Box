package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单联动条件树节点视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单联动条件节点视图对象")
public class DynamicFormLinkageNodeVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点 ID")
    private String id;

    @Schema(description = "所属规则 ID")
    private String ruleId;

    @Schema(description = "父节点 ID")
    private String parentId;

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

    @Schema(description = "子节点列表（AND / OR 逻辑节点）")
    private List<DynamicFormLinkageNodeVO> children;

}

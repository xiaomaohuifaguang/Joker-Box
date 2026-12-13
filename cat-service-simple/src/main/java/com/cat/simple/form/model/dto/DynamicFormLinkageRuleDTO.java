package com.cat.simple.form.model.dto;

import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段联动规则入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "动态表单字段联动规则入参")
public class DynamicFormLinkageRuleDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "规则名称")
    private String name;

    @Schema(description = "目标字段 fieldId")
    private String targetFieldId;

    @Schema(description = "动作类型")
    private DynamicFormLinkageActionType actionType;

    @Schema(description = "动作参数")
    private Object actionValue;

    @Schema(description = "是否启用（默认 true）")
    private Boolean enable;

    @Schema(description = "排序")
    private Integer sortOrder;

    @Schema(description = "条件树根节点列表")
    private List<DynamicFormLinkageNodeDTO> conditionTree;

}

package com.cat.simple.process.model.vo;

import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 网关条件规则树节点视图
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "网关条件规则树节点")
public class ProcessGatewayConditionNodeVO {

    @Schema(description = "节点 ID")
    private Long id;

    @Schema(description = "父节点 ID（根节点为 null）")
    private Long parentId;

    @Schema(description = "节点类型：AND / OR / CONDITION")
    private String nodeType;

    @Schema(description = "取值来源分类：FORM_FIELD / PROCESS_VARIABLE")
    private NodeFieldCategoryEnum category;

    @Schema(description = "字段标识（表单 fieldId 或流程变量名）")
    private String fieldKey;

    @Schema(description = "运算符：EQ / NE / GT / LT / GE / LE / IN / NOT_IN / EMPTY / NOT_EMPTY / REGEX")
    private String operator;

    @Schema(description = "比较目标值")
    private Object value;

    @Schema(description = "同级排序")
    private Integer sort;

    @Schema(description = "子节点列表")
    private List<ProcessGatewayConditionNodeVO> children;

}

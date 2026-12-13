package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 流程网关条件配置视图
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程网关条件配置")
public class ProcessGatewayConditionVO {

    @Schema(description = "条件配置 ID")
    private Long id;

    @Schema(description = "BPMN sequenceFlow ID")
    private String sequenceFlowId;

    @Schema(description = "源网关节点 ID")
    private String sourceNodeId;

    @Schema(description = "目标节点 ID")
    private String targetNodeId;

    @Schema(description = "条件类型：NATIVE / CUSTOM")
    private String conditionType;

    @Schema(description = "是否为默认走向")
    private Boolean isDefault;

    @Schema(description = "NATIVE 模式下的 JUEL 表达式")
    private String nativeExpression;

    @Schema(description = "CUSTOM 模式下的规则树")
    private List<ProcessGatewayConditionNodeVO> ruleTree;

}

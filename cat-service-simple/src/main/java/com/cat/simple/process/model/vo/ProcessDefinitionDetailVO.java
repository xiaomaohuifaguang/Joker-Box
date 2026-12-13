package com.cat.simple.process.model.vo;

import com.cat.simple.process.model.designer.RawData;
import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 流程定义设计器详情视图（含画布、XML、表单绑定、字段权限与网关条件）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程定义详情信息")
public class ProcessDefinitionDetailVO extends ProcessDefinitionVO {

    @Schema(description = "BPMN XML 内容")
    private String xmlStr;

    @Schema(description = "流程画布数据")
    private RawData rawData;

    @Schema(description = "全局表单绑定")
    private ProcessDefinitionFormVO globalFormBinding;

    @Schema(description = "节点表单绑定列表")
    private List<ProcessDefinitionFormVO> nodeFormBindings;

    @Schema(description = "节点字段权限列表")
    private List<ProcessNodeFieldPermissionVO> nodeFieldPermissions;

    @Schema(description = "网关条件配置列表")
    private List<ProcessGatewayConditionVO> gatewayConditions;

}

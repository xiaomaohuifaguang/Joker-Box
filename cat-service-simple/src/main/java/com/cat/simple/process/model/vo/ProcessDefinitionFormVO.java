package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 流程定义表单绑定视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程定义表单绑定")
public class ProcessDefinitionFormVO {

    @Schema(description = "绑定记录 ID")
    private Long id;

    @Schema(description = "表单 ID")
    private String formId;

    @Schema(description = "绑定的表单版本号（快照锁定）")
    private String formVersion;

    @Schema(description = "绑定类型：GLOBAL-全局默认 / NODE-节点绑定")
    private String bindType;

    @Schema(description = "BPMN 节点 ID（GLOBAL 时为空）")
    private String nodeId;

    @Schema(description = "节点是否继承主表单字段：0-否 / 1-是")
    private String inheritMainForm;

}

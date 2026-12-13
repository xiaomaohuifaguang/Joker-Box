package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 流程节点字段权限视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程节点字段权限")
public class ProcessNodeFieldPermissionVO {

    @Schema(description = "权限记录 ID")
    private Long id;

    @Schema(description = "BPMN 节点 ID")
    private String nodeId;

    @Schema(description = "字段标识（对应表单字段 key）")
    private String fieldKey;

    @Schema(description = "权限：VISIBLE / READONLY / HIDDEN / REQUIRED")
    private String permission;

}

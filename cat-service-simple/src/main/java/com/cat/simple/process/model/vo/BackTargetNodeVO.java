package com.cat.simple.process.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

/**
 * 可驳回目标节点视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "可驳回目标节点")
public class BackTargetNodeVO {

    @Schema(description = "BPMN 节点 ID")
    private String nodeId;

    @Schema(description = "节点名称")
    private String nodeName;

}

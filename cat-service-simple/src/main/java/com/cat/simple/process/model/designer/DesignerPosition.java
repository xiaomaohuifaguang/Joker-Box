package com.cat.simple.process.model.designer;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 流程设计器画布节点坐标
 */
@Data
@Schema(description = "节点坐标")
public class DesignerPosition {

    @Schema(description = "X 坐标")
    private Double x;

    @Schema(description = "Y 坐标")
    private Double y;

}

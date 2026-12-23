package com.cat.simple.process.model.dto;

import com.cat.simple.process.model.designer.RawData;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 流程定义画布发布预校验入参（只读不落库，与保存入参同构）
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程定义画布预校验入参")
public class ProcessDefinitionValidateDTO {

    @Schema(description = "流程定义 ID（可选，新建未保存草稿时可不传）")
    private Integer id;

    @Schema(description = "流程定义名称")
    private String processName;

    @Schema(description = "流程分类编码（default / oa）")
    private String processCategory;

    @Schema(description = "流程描述")
    private String processDescription;

    @Schema(description = "流程设计器画布数据")
    private RawData rawData;

    @Schema(description = "全局主表单绑定（可选）")
    private ProcessDefinitionFormBindingDTO globalFormBinding;

}

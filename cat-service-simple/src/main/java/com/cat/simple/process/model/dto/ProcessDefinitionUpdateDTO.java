package com.cat.simple.process.model.dto;

import com.cat.simple.process.model.designer.RawData;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 更新流程定义草稿入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "更新流程定义入参")
public class ProcessDefinitionUpdateDTO {

    @NotNull(message = "流程定义 ID 不能为空")
    @Schema(description = "流程定义 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "流程名称不能为空")
    @Schema(description = "流程定义名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String processName;

    @NotBlank(message = "流程分类不能为空")
    @Schema(description = "流程分类编码（default / oa）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String processCategory;

    @Schema(description = "流程描述")
    private String processDescription;

    @NotNull(message = "流程画布数据不能为空")
    @Schema(description = "流程设计器画布数据", requiredMode = Schema.RequiredMode.REQUIRED)
    private RawData rawData;

    @Schema(description = "全局主表单绑定（可选）")
    private ProcessDefinitionFormBindingDTO globalFormBinding;

}

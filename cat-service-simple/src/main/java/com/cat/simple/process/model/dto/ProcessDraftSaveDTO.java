package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.util.Map;

/**
 * 保存/更新流程草稿入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "保存流程草稿入参")
public class ProcessDraftSaveDTO {

    @Schema(description = "草稿流程实例 ID（更新已有草稿时传入，新建草稿不传）")
    private Integer id;

    @Schema(description = "流程定义 ID（新建草稿时必填）")
    private Integer processDefinitionId;

    @Schema(description = "流程标题")
    private String title;

    @Schema(description = "全局主表单填报数据（fieldId -> value）")
    private Map<String, Object> globalFormData;

}

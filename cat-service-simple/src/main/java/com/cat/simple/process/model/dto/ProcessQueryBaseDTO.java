package com.cat.simple.process.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 前台流程实例/任务分页查询公共入参基类
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "流程实例与任务分页查询公共入参")
public class ProcessQueryBaseDTO extends PageQuery {

    @NotBlank(message = "流程分类不能为空")
    @Schema(description = "流程分类编码（default / oa，必填）", requiredMode = Schema.RequiredMode.REQUIRED, example = "default")
    private String processCategory;

    @Schema(description = "流程定义 ID")
    private Integer processDefinitionId;

    @Schema(description = "流程状态（0-草稿 / 1-审批中 / 10-已完成 / 11-已终止 / 20-已挂起）")
    private String processStatus;

    @Schema(description = "创建时间起始（yyyy-MM-dd HH:mm:ss）")
    private String startTime;

    @Schema(description = "创建时间结束（yyyy-MM-dd HH:mm:ss）")
    private String endTime;

}

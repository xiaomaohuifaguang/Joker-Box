package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 流程发起页信息视图（含起始节点表单结构与下一跳自选候选人）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程发起页配置信息")
public class ProcessStartInfoVO extends ProcessDefinitionVO {

    @Schema(description = "发起页表单配置")
    private TaskFormVO startForm;

    @Schema(description = "下一跳用户任务候选信息")
    private List<NextUserTaskInfoVO> nextUserTaskInfos;

    @Schema(description = "是否允许发起阶段手动抄送")
    private Boolean allowCopy;

    @Schema(description = "发起阶段抄送选人范围（all / same_org / specified，仅 allowCopy 为 true 时返回）")
    private String copyScope;

}

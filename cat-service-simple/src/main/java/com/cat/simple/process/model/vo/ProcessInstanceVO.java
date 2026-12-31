package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程实例摘要视图（用于分页、保存草稿与发起返回，零深层嵌套）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程实例摘要信息")
public class ProcessInstanceVO {

    @Schema(description = "流程实例业务 ID")
    private Integer id;

    @Schema(description = "流程定义 ID")
    private Integer processDefinitionId;

    @Schema(description = "流程定义版本")
    private String processDefinitionVersion;

    @Schema(description = "流程定义名称")
    private String processDefinitionName;

    @Schema(description = "流程分类编码")
    private String processCategory;

    @Schema(description = "流程分类名称")
    private String processCategoryName;

    @Schema(description = "流程标题")
    private String title;

    @Schema(description = "流程编号")
    private String code;

    @Schema(description = "Flowable 流程实例 ID")
    private String processInstanceId;

    @Schema(description = "流程状态：0-草稿 / 1-审批中 / 10-已完成 / 11-已终止 / 20-已挂起")
    private String processStatus;

    @Schema(description = "申请人用户 ID")
    private String createBy;

    @Schema(description = "申请人昵称")
    private String createByName;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "当前用户最后一次办理时间（仅审批中心我已办列表有值）")
    private LocalDateTime lastHandleTime;

}

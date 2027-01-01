package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程运行时任务视图（以任务 {@code taskId} 为行粒度，平铺所属流程摘要字段）
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程运行时任务信息")
public class ProcessTaskVO {

    @Schema(description = "Flowable 运行时任务 ID（表格唯一键）")
    private String taskId;

    @Schema(description = "当前任务节点名称")
    private String taskName;

    @Schema(description = "当前任务 BPMN 节点 Key")
    private String taskDefinitionKey;

    @Schema(description = "任务到达时间")
    private LocalDateTime taskCreateTime;

    @Schema(description = "委派状态（PENDING-待受托人回复 / RESOLVED-已回复归还）")
    private String delegationState;

    @Schema(description = "原委派人用户 ID")
    private String owner;

    @Schema(description = "原委派人昵称")
    private String ownerName;

    @Schema(description = "当前办理人/受托人用户 ID")
    private String assignee;

    @Schema(description = "当前办理人/受托人昵称")
    private String assigneeName;

    @Schema(description = "临时加签类型（before-前加签 / after-后加签；非临时加签任务为空）")
    private String addSignType;

    @Schema(description = "加签发起人用户 ID")
    private String addSignFromUserId;

    @Schema(description = "加签发起人昵称")
    private String addSignFromUserName;

    @Schema(description = "所属流程实例业务 ID")
    private Integer instanceId;

    @Schema(description = "Flowable 流程实例 ID")
    private String processInstanceId;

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

    @Schema(description = "流程状态：0-草稿 / 1-审批中 / 10-已完成 / 11-已终止 / 20-已挂起")
    private String processStatus;

    @Schema(description = "申请人用户 ID")
    private String createBy;

    @Schema(description = "申请人昵称")
    private String createByName;

    @Schema(description = "流程创建时间")
    private LocalDateTime createTime;

    @Schema(description = "流程更新时间")
    private LocalDateTime updateTime;

}

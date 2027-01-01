package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 流程实例详情视图（含审批按钮、驳回配置、任务表单、下跳候选人与流程轨迹）
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程实例详情信息")
public class ProcessInstanceDetailVO extends ProcessInstanceVO {

    @Schema(description = "当前办理任务 ID")
    private String taskId;

    @Schema(description = "当前办理任务名称")
    private String taskName;

    @Schema(description = "当前任务委派状态（PENDING-待回复 / RESOLVED-已归还）")
    private String delegationState;

    @Schema(description = "当前任务原委派人用户 ID")
    private String owner;

    @Schema(description = "当前任务原委派人昵称")
    private String ownerName;

    @Schema(description = "当前任务办理人/受托人用户 ID")
    private String assignee;

    @Schema(description = "当前任务办理人/受托人昵称")
    private String assigneeName;

    @Schema(description = "当前任务转办选人范围（all / same_org / candidate_pool / specified）")
    private String transferScope;

    @Schema(description = "当前任务委派选人范围（all / same_org / candidate_pool / specified）")
    private String delegateScope;

    @Schema(description = "草稿态是否允许发起时手动抄送")
    private Boolean allowCopy;

    @Schema(description = "当前抄送选人范围（草稿态：all / same_org / specified；任务办理态：all / same_org / candidate_pool / specified）")
    private String copyScope;

    @Schema(description = "当前任务加签选人范围（all / same_org / candidate_pool / specified）")
    private String addSignScope;

    @Schema(description = "当前任务允许的加签方式列表（单人/认领：[before, after]；多实例：[before, after, parallel]）")
    private List<String> allowedAddSignTypes;

    @Schema(description = "当前任务所处的临时加签方式（before-前加签 / after-后加签）")
    private String addSignType;

    @Schema(description = "当前任务加签发起人用户 ID")
    private String addSignFromUserId;

    @Schema(description = "当前任务加签发起人昵称")
    private String addSignFromUserName;

    @Schema(description = "当前临时加签链在当前办理人之后剩余待审人数（0 表示当前为链尾最后一人）")
    private Integer addSignPendingCount;

    @Schema(description = "当前任务允许的操作按钮列表")
    private List<String> buttonActions;

    @Schema(description = "当前任务驳回配置")
    private BackConfigVO backConfig;

    @Schema(description = "当前待办命中直返栈时的提示信息（无待直返时为 null）")
    private PendingDirectReturnVO pendingDirectReturn;

    @Schema(description = "当前任务表单渲染数据")
    private TaskFormVO taskForm;

    @Schema(description = "下一跳用户任务候选信息")
    private List<NextUserTaskInfoVO> nextUserTaskInfos;

    @Schema(description = "流程运行轨迹与审批记录")
    private ProcessTrackVO processTrack;

}

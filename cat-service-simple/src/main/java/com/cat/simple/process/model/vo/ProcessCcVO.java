package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 审批中心「抄送我的」列表项视图
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "流程抄送收件箱项")
public class ProcessCcVO {

    @Schema(description = "抄送记录 ID")
    private Integer ccId;

    @Schema(description = "流程实例业务 ID")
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

    @Schema(description = "流程发起时间")
    private LocalDateTime createTime;

    @Schema(description = "最近一次触发抄送的节点 ID")
    private String lastNodeId;

    @Schema(description = "最近一次触发抄送的节点名称")
    private String lastNodeName;

    @Schema(description = "最近一次抄送来源：AUTO-自动抄送节点 / MANUAL-手动抄送")
    private String lastSourceType;

    @Schema(description = "最近一次抄送发起人 ID（自动抄送节点为空）")
    private String lastFromUserId;

    @Schema(description = "最近一次抄送发起人昵称")
    private String lastFromUserName;

    @Schema(description = "最近一次抄送附言")
    private String lastRemark;

    @Schema(description = "该流程实例累计抄送次数")
    private Integer ccCount;

    @Schema(description = "阅读状态：0-未读 / 1-已读")
    private String readStatus;

    @Schema(description = "最近一次阅读时间")
    private LocalDateTime readTime;

    @Schema(description = "最近一次抄送时间")
    private LocalDateTime lastCcTime;

}

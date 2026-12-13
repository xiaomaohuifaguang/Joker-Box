package com.cat.simple.process.model.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程处理记录视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程处理记录")
public class ProcessHandleInfoVO {

    @Schema(description = "记录 ID")
    private Integer id;

    @Schema(description = "流程实例业务 ID")
    private Integer processInstanceId;

    @Schema(description = "Flowable 任务 ID")
    private String taskId;

    @Schema(description = "任务名称")
    private String taskName;

    @Schema(description = "处理人用户 ID")
    private String handleUser;

    @Schema(description = "处理人昵称")
    private String handleUserName;

    @Schema(description = "处理类型（apply / pass / auto_pass / reject / back / claim 等）")
    private String handleType;

    @Schema(description = "审批意见/备注")
    private String remark;

    @Schema(description = "处理时间（精确到毫秒）")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss.SSS", timezone = "GMT+8")
    private LocalDateTime handleTime;

    @Schema(description = "节点审批轮次")
    private Integer round;

    @Schema(description = "BPMN 节点 ID")
    private String taskDefinitionKey;

    @Schema(description = "扩展 JSON 信息")
    private String extra;

}

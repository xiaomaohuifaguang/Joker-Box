package com.cat.simple.process.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 运行时任务只读查询投影（以 Flowable {@code ACT_RU_TASK} 为驱动表，关联业务流程实例摘要）
 */
@Data
@Accessors(chain = true)
public class ProcessTaskRow {

    private String taskId;

    private String taskName;

    private String taskDefinitionKey;

    private LocalDateTime taskCreateTime;

    private String delegationState;

    private String owner;

    private String assignee;

    private String addSignStateJson;

    private Integer instanceId;

    private String processInstanceId;

    private Integer processDefinitionId;

    private String processDefinitionVersion;

    private String processDefinitionName;

    private String processCategory;

    private String title;

    private String code;

    private String processStatus;

    private String createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

}

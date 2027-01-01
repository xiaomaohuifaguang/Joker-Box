package com.cat.simple.process.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 审批中心「抄送我的」分页只读投影（联查抄送收件箱、流程实例与流程定义，非数据库表实体）
 */
@Data
@Accessors(chain = true)
public class ProcessCcRow {

    private Integer ccId;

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

    private String lastNodeId;

    private String lastNodeName;

    private String lastSourceType;

    private String lastFromUserId;

    private String lastRemark;

    private Integer ccCount;

    private String readStatus;

    private LocalDateTime readTime;

    private LocalDateTime lastCcTime;

}

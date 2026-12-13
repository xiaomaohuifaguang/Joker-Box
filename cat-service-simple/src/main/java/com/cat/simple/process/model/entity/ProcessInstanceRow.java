package com.cat.simple.process.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程实例只读查询投影（关联流程定义名称及可选运行时任务字段，非数据库表实体）
 */
@Data
@Accessors(chain = true)
public class ProcessInstanceRow {

    private Integer id;

    private Integer processDefinitionId;

    private String processDefinitionVersion;

    private String processDefinitionName;

    private String title;

    private String code;

    private String processInstanceId;

    private String processStatus;

    private String createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private String taskId;

    private String taskName;

}

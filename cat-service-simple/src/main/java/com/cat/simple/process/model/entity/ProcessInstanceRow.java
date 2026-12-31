package com.cat.simple.process.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程实例只读查询投影（关联流程定义名称、分类及可选最近办理时间，非数据库表实体）
 */
@Data
@Accessors(chain = true)
public class ProcessInstanceRow {

    private Integer id;

    private Integer processDefinitionId;

    private String processDefinitionVersion;

    private String processKey;

    private String processDefinitionName;

    private String processCategory;

    private String title;

    private String code;

    private String processInstanceId;

    private String processStatus;

    private String createBy;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;

    private LocalDateTime lastHandleTime;

}

package com.cat.simple.process.model.entity;

import lombok.Data;

/**
 * 流程实例按状态分组计数投影
 */
@Data
public class ProcessStatusCountRow {

    private String processStatus;

    private long count;

}

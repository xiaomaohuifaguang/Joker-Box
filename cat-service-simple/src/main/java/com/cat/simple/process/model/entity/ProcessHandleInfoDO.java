package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程处理记录表（{@code cat_process_handle_info}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_handle_info")
public class ProcessHandleInfoDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private Integer processInstanceId;

    private String taskId;

    private String taskName;

    private String handleUser;

    private String handleType;

    private String remark;

    private LocalDateTime handleTime;

    private Integer round;

    private String taskDefinitionKey;

    private String extra;

}

package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程实例表（{@code cat_process_instance}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_instance")
public class ProcessInstanceDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Integer id;

    private Integer processDefinitionId;

    private String processDefinitionVersion;

    private String title;

    private String code;

    private String processInstanceId;

    private String processStatus;

    @TableLogic
    @TableField(fill = FieldFill.INSERT)
    private String deleted;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}

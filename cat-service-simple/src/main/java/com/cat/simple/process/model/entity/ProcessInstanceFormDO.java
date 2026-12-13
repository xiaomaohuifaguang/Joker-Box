package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程实例与表单实例关联表（{@code cat_process_instance_form}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_instance_form")
public class ProcessInstanceFormDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processInstanceId;

    private String nodeId;

    private String formId;

    private String formVersion;

    private String formInstanceId;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}

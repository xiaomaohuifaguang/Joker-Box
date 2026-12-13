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
 * 流程定义与动态表单绑定表（{@code cat_process_definition_form}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_definition_form")
public class ProcessDefinitionFormDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processDefinitionId;

    private String version;

    private String formId;

    private String formVersion;

    private String bindType;

    private String nodeId;

    private String inheritMainForm;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}

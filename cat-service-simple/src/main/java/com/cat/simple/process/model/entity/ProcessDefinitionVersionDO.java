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
 * 流程定义版本元数据表（{@code cat_process_definition_version}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_definition_version")
public class ProcessDefinitionVersionDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processDefinitionId;

    private String version;

    private Integer versionNum;

    private String flowableDeploymentId;

    private String flowableProcDefId;

    private String publishRemark;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}

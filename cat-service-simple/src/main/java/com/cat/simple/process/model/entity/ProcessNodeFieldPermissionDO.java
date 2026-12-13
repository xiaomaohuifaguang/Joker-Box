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
 * 流程节点字段权限表（{@code cat_process_node_field_permission}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_node_field_permission")
public class ProcessNodeFieldPermissionDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processDefinitionId;

    private String version;

    private String nodeId;

    private String fieldKey;

    private String permission;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}

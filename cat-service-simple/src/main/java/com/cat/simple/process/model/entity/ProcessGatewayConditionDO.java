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
 * 流程网关条件配置表（{@code cat_process_gateway_condition}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName("cat_process_gateway_condition")
public class ProcessGatewayConditionDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processDefinitionId;

    private String version;

    private String sequenceFlowId;

    private String sourceNodeId;

    private String targetNodeId;

    private String conditionType;

    private Boolean isDefault;

    private String nativeExpression;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}

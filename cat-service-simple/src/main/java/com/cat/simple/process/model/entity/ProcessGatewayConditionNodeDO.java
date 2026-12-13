package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.process.enums.NodeFieldCategoryEnum;
import com.cat.simple.process.mapper.handler.ProcessConditionValueTypeHandler;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 网关条件规则树节点表（{@code cat_process_gateway_condition_node}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_process_gateway_condition_node", autoResultMap = true)
public class ProcessGatewayConditionNodeDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Long conditionId;

    private Long parentId;

    private String nodeType;

    private NodeFieldCategoryEnum category;

    private String fieldKey;

    private String operator;

    @TableField(typeHandler = ProcessConditionValueTypeHandler.class)
    private Object value;

    private Integer sort;

}

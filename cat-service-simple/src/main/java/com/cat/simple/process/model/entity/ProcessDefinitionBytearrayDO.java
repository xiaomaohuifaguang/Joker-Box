package com.cat.simple.process.model.entity;

import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.cat.simple.process.mapper.handler.ProcessRawDataTypeHandler;
import com.cat.simple.process.model.designer.RawData;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 流程定义 BPMN 与画布快照表（{@code cat_process_definition_bytearray}）持久化实体
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_process_definition_bytearray", autoResultMap = true)
public class ProcessDefinitionBytearrayDO {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    private Integer processDefinitionId;

    private String version;

    private byte[] xml;

    @TableField(value = "raw_data", typeHandler = ProcessRawDataTypeHandler.class)
    private RawData rawData;

    private String createBy;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createTime;

}

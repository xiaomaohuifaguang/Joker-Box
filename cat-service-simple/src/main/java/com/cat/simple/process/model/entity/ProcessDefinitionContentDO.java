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
 * 流程定义版本大字段内容表（{@code cat_process_definition_content}）持久化实体
 * <p>
 * 与 {@link ProcessDefinitionVersionDO} 采用 1:1 共享主键 {@code version_id}。
 * </p>
 */
@Data
@Accessors(chain = true)
@TableName(value = "cat_process_definition_content", autoResultMap = true)
public class ProcessDefinitionContentDO {

    @TableId(value = "version_id", type = IdType.INPUT)
    private Long versionId;

    private Integer processDefinitionId;

    @TableField(value = "raw_data", typeHandler = ProcessRawDataTypeHandler.class)
    private RawData rawData;

    private byte[] xml;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updateTime;

}

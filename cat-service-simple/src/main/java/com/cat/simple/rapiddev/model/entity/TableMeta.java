package com.cat.simple.rapiddev.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据库表基础元数据投影（来自 {@code information_schema.TABLES}，非业务持久化表实体）
 */
@Data
@Accessors(chain = true)
public class TableMeta implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String tableName;

    private String tableComment;

    private LocalDateTime createTime;

}

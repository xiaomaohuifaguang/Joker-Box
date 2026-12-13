package com.cat.simple.rapiddev.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 数据库列元数据投影（来自 {@code information_schema.COLUMNS}，非业务持久化表实体）
 */
@Data
@Accessors(chain = true)
public class ColumnMeta implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String columnName;

    private String dataType;

    private String columnType;

    private String isNullable;

    private String columnKey;

    private String extra;

    private String columnDefault;

    private String columnComment;

    private Long characterMaximumLength;

}

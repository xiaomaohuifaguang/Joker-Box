package com.cat.simple.rapiddev.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据库表摘要视图对象（供前端选表下拉列表使用）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "数据库表摘要视图对象")
public class TableSummaryVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "数据库表名")
    private String tableName;

    @Schema(description = "表注释")
    private String tableComment;

    @Schema(description = "建表时间")
    private LocalDateTime createTime;

}

package com.cat.simple.codetable.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 码表项视图对象
 */
@Data
@Schema(description = "码表项视图对象")
public class CodeItemVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "码表项 ID")
    private String id;

    @Schema(description = "码表 ID")
    private String tableId;

    @Schema(description = "父级码表项 ID")
    private String parentId;

    @Schema(description = "标签")
    private String label;

    @Schema(description = "值")
    private String value;

    @Schema(description = "排序")
    private Integer sort;

    @Schema(description = "状态（0-停用，1-启用）")
    private String status;

    @Schema(description = "备注")
    private String remark;

    @Schema(description = "创建人")
    private String createBy;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

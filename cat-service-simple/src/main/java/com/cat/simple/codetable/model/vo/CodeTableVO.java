package com.cat.simple.codetable.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 码表视图对象
 */
@Data
@Schema(description = "码表视图对象")
public class CodeTableVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "码表 ID")
    private String id;

    @Schema(description = "码表编码")
    private String code;

    @Schema(description = "码表名称")
    private String name;

    @Schema(description = "是否树形（0-否，1-是）")
    private String tree;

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

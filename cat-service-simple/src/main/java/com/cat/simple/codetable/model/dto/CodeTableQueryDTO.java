package com.cat.simple.codetable.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 码表分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "码表分页查询参数")
public class CodeTableQueryDTO extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "码表编码（模糊匹配）")
    private String code;

    @Schema(description = "码表名称（模糊匹配）")
    private String name;

    @Schema(description = "是否树形（0-否，1-是）")
    private String tree;

    @Schema(description = "状态（0-停用，1-启用）")
    private String status;

}

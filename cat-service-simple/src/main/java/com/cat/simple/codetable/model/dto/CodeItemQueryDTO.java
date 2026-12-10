package com.cat.simple.codetable.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 码表项查询参数
 */
@Data
@Schema(description = "码表项查询参数")
public class CodeItemQueryDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "码表id不能为空")
    @Schema(description = "码表 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String tableId;

    @Schema(description = "父级码表项 ID")
    private String parentId;

    @Schema(description = "标签（模糊匹配）")
    private String label;

    @Schema(description = "值（模糊匹配）")
    private String value;

    @Schema(description = "状态（0-停用，1-启用）")
    private String status;

}

package com.cat.simple.codetable.model.dto;

import com.cat.simple.codetable.constant.CodeTableConstants;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 更新码表项请求参数
 */
@Data
@Schema(description = "更新码表项请求参数")
public class CodeItemUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "码表项id不能为空")
    @Schema(description = "码表项 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @NotBlank(message = "码表id不能为空")
    @Schema(description = "码表 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String tableId;

    @Schema(description = "父级码表项 ID（仅树形码表有效，留空表示顶级）")
    private String parentId;

    @NotBlank(message = "码表项标签不能为空")
    @Size(max = 128, message = "码表项标签长度不能超过128")
    @Schema(description = "展示标签", requiredMode = Schema.RequiredMode.REQUIRED)
    private String label;

    @NotBlank(message = "码表项值不能为空")
    @Size(max = 128, message = "码表项值长度不能超过128")
    @Schema(description = "选项值", requiredMode = Schema.RequiredMode.REQUIRED)
    private String value;

    @Schema(description = "排序值（默认 0）")
    private Integer sort;

    @NotBlank(message = "状态只能为0或1")
    @Pattern(regexp = CodeTableConstants.FLAG_REGEX, message = "状态只能为0或1")
    @Schema(description = "状态（0-停用，1-启用）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String status;

    @Schema(description = "备注")
    private String remark;

}

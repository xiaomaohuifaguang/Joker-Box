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
 * 更新码表请求参数
 */
@Data
@Schema(description = "更新码表请求参数")
public class CodeTableUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "码表id不能为空")
    @Schema(description = "码表 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @NotBlank(message = "码表编码不能为空")
    @Pattern(regexp = CodeTableConstants.CODE_REGEX, message = "码表编码格式不正确")
    @Schema(description = "码表编码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String code;

    @NotBlank(message = "码表名称不能为空")
    @Size(max = 64, message = "码表名称长度不能超过64")
    @Schema(description = "码表名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank(message = "是否树形只能为0或1")
    @Pattern(regexp = CodeTableConstants.FLAG_REGEX, message = "是否树形只能为0或1")
    @Schema(description = "是否树形（0-否，1-是）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String tree;

    @NotBlank(message = "状态只能为0或1")
    @Pattern(regexp = CodeTableConstants.FLAG_REGEX, message = "状态只能为0或1")
    @Schema(description = "状态（0-停用，1-启用）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String status;

    @Schema(description = "备注")
    private String remark;

}

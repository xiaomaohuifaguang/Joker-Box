package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 批量上报/保存 API 路径入参
 */
@Data
@Schema(description = "API 路径保存入参")
public class ApiPathSaveDTO {

    @Schema(description = "API 路径", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "API路径不能为空")
    private String path;

    @Schema(description = "是否白名单（1-是，0-否）", example = "0")
    @Pattern(regexp = "[01]", message = "白名单标识只能为0或1")
    private String whiteList;

    @Schema(description = "接口名称")
    private String name;

    @Schema(description = "分组名称")
    private String groupName;

}

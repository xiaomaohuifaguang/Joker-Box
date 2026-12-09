package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * 更新 API 路径白名单入参
 */
@Data
@Schema(description = "更新 API 路径入参")
public class ApiPathUpdateDTO {

    @Schema(description = "服务名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "服务名称不能为空")
    private String server;

    @Schema(description = "API 路径", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "API路径不能为空")
    private String path;

    @Schema(description = "是否白名单（1-是，0-否）", requiredMode = Schema.RequiredMode.REQUIRED, example = "0")
    @NotBlank(message = "白名单标识不能为空")
    @Pattern(regexp = "[01]", message = "白名单标识只能为0或1")
    private String whiteList;

}

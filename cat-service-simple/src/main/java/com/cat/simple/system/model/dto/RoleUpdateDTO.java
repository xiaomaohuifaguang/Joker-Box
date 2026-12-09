package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 角色基础信息更新入参
 */
@Data
@Schema(description = "角色基础信息更新入参")
public class RoleUpdateDTO {

    @Schema(description = "角色 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "角色ID不能为空")
    private Integer id;

    @Schema(description = "角色名称")
    @Size(max = 100, message = "角色名称长度不能超过100")
    private String name;

    @Schema(description = "后台管理权限（0-否，1-是）", example = "0")
    @Pattern(regexp = "[01]", message = "后台管理权限标识只能为0或1")
    private String admin;

}

package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增菜单入参
 */
@Data
@Schema(description = "新增菜单入参")
public class MenuCreateDTO {

    @Schema(description = "父级菜单 ID（默认 -1 后台根，-2 前台根）", example = "-1")
    private Integer parentId;

    @Schema(description = "路由路径", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "菜单路由不能为空")
    @Size(max = 255, message = "菜单路由长度不能超过255")
    private String path;

    @Schema(description = "菜单名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "菜单名称不能为空")
    @Size(max = 100, message = "菜单名称长度不能超过100")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "排序", example = "0")
    private Integer sort;

    @Schema(description = "菜单类型（-1 后台，-2 前台）", example = "-1")
    private Integer menuType;

    @Schema(description = "是否白名单（1-是，0-否）", example = "0")
    @Pattern(regexp = "[01]", message = "白名单标识只能为0或1")
    private String whiteList;

}

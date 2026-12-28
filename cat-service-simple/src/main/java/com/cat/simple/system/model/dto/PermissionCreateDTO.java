package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增权限资源节点入参
 */
@Data
@Schema(description = "新增权限资源节点入参")
public class PermissionCreateDTO {

    @Schema(description = "父节点 ID（默认 0 表示根节点）", example = "0")
    private Integer parentId;

    @Schema(description = "所属端（ADMIN/FRONT；父节点 > 0 时自动继承父节点 scope）", example = "ADMIN")
    private String scope;

    @Schema(description = "节点类型（DIR/MENU/ROUTE/ACTION）", requiredMode = Schema.RequiredMode.REQUIRED, example = "MENU")
    @NotBlank(message = "节点类型不能为空")
    private String type;

    @Schema(description = "节点展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "节点名称不能为空")
    @Size(max = 100, message = "节点名称长度不能超过100")
    private String name;

    @Schema(description = "权限标识码（ACTION 必填且全局唯一，如 system:user:add）")
    @Size(max = 128, message = "权限标识码长度不能超过128")
    private String code;

    @Schema(description = "前端路由路径（MENU/ROUTE 必填，DIR 可选，ACTION 强制为空）")
    @Size(max = 255, message = "路由路径长度不能超过255")
    private String path;

    @Schema(description = "仅 ROUTE 使用：进入该非菜单路由时侧边栏高亮的菜单 path")
    @Size(max = 255, message = "高亮菜单路径长度不能超过255")
    private String activeMenu;

    @Schema(description = "图标")
    @Size(max = 100, message = "图标长度不能超过100")
    private String icon;

    @Schema(description = "同级升序排序", example = "0")
    private Integer sort;

    @Schema(description = "访问策略（ROLE/LOGIN/PUBLIC；ADMIN 端禁配 PUBLIC）", example = "ROLE")
    private String accessMode;

    @Schema(description = "状态（1-启用，0-停用）", example = "1")
    @Pattern(regexp = "[01]", message = "状态只能为0或1")
    private String status;

    @Schema(description = "备注说明")
    @Size(max = 255, message = "描述长度不能超过255")
    private String description;

}

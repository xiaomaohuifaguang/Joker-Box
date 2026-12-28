package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改权限资源节点入参
 */
@Data
@Schema(description = "修改权限资源节点入参")
public class PermissionUpdateDTO {

    @Schema(description = "节点 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotNull(message = "节点ID不能为空")
    private Integer id;

    @Schema(description = "父节点 ID（禁止跨端移动或成环）")
    private Integer parentId;

    @Schema(description = "所属端（ADMIN/FRONT，不允许跨端变更）")
    private String scope;

    @Schema(description = "节点类型（DIR/MENU/ROUTE/ACTION）", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "节点类型不能为空")
    private String type;

    @Schema(description = "节点展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    @NotBlank(message = "节点名称不能为空")
    @Size(max = 100, message = "节点名称长度不能超过100")
    private String name;

    @Schema(description = "权限标识码（ACTION 必填且全局唯一）")
    @Size(max = 128, message = "权限标识码长度不能超过128")
    private String code;

    @Schema(description = "前端路由路径（MENU/ROUTE 必填，DIR 可选，ACTION 强制为空）")
    @Size(max = 255, message = "路由路径长度不能超过255")
    private String path;

    @Schema(description = "仅 ROUTE 使用：侧边栏高亮菜单 path")
    @Size(max = 255, message = "高亮菜单路径长度不能超过255")
    private String activeMenu;

    @Schema(description = "图标")
    @Size(max = 100, message = "图标长度不能超过100")
    private String icon;

    @Schema(description = "同级升序排序")
    private Integer sort;

    @Schema(description = "访问策略（ROLE/LOGIN/PUBLIC；ADMIN 端禁配 PUBLIC）")
    private String accessMode;

    @Schema(description = "状态（1-启用，0-停用）")
    @Pattern(regexp = "[01]", message = "状态只能为0或1")
    private String status;

    @Schema(description = "备注说明")
    @Size(max = 255, message = "描述长度不能超过255")
    private String description;

}

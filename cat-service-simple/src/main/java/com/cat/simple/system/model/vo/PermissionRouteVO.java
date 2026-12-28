package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 已授权路由视图对象（含 MENU 与非菜单 ROUTE）
 */
@Data
@Schema(description = "已授权路由视图对象")
public class PermissionRouteVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点 ID")
    private Integer id;

    @Schema(description = "父节点 ID")
    private Integer parentId;

    @Schema(description = "节点类型（MENU/ROUTE）")
    private String type;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "前端路由路径")
    private String path;

    @Schema(description = "侧边栏高亮菜单路径（ROUTE 缺省时后端自动回溯最近 MENU 祖先）")
    private String activeMenu;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "描述说明")
    private String description;

}

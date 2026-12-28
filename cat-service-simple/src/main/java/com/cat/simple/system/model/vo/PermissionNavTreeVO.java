package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 导航菜单树节点视图对象（仅含有效启用的 DIR 与 MENU）
 */
@Data
@Schema(description = "导航菜单树节点")
public class PermissionNavTreeVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点 ID")
    private Integer id;

    @Schema(description = "父节点 ID")
    private Integer parentId;

    @Schema(description = "节点类型（DIR/MENU）")
    private String type;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "前端路由路径")
    private String path;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "描述说明")
    private String description;

    @Schema(description = "排序值")
    private Integer sort;

    @Schema(description = "子菜单列表")
    private List<PermissionNavTreeVO> children = new ArrayList<>();

}

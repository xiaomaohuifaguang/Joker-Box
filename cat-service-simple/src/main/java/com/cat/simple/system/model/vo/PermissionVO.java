package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 权限资源视图对象（列表/详情）
 */
@Data
@Schema(description = "权限资源视图对象")
public class PermissionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点 ID")
    private Integer id;

    @Schema(description = "父节点 ID（0 表示根节点）")
    private Integer parentId;

    @Schema(description = "所属端（ADMIN/FRONT）")
    private String scope;

    @Schema(description = "节点类型（DIR/MENU/ROUTE/ACTION）")
    private String type;

    @Schema(description = "节点展示名称")
    private String name;

    @Schema(description = "权限标识码")
    private String code;

    @Schema(description = "前端路由路径")
    private String path;

    @Schema(description = "侧边栏高亮菜单路径（仅 ROUTE 使用）")
    private String activeMenu;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "同级升序排序")
    private Integer sort;

    @Schema(description = "访问策略（ROLE/LOGIN/PUBLIC）")
    private String accessMode;

    @Schema(description = "状态（1-启用，0-停用）")
    private String status;

    @Schema(description = "备注说明")
    private String description;

    @Schema(description = "创建人用户 ID")
    private Integer createBy;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

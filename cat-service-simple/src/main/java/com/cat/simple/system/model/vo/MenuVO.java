package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 菜单视图对象（列表/详情）
 */
@Data
@Schema(description = "菜单视图对象")
public class MenuVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "菜单 ID")
    private Integer id;

    @Schema(description = "父级菜单 ID")
    private Integer parentId;

    @Schema(description = "路由路径")
    private String path;

    @Schema(description = "菜单名称")
    private String name;

    @Schema(description = "描述")
    private String description;

    @Schema(description = "创建人 ID")
    private String userId;

    @Schema(description = "图标")
    private String icon;

    @Schema(description = "排序")
    private Integer sort;

    @Schema(description = "菜单类型（-1 后台，-2 前台）")
    private Integer menuType;

    @Schema(description = "是否白名单（1-是，0-否）")
    private String whiteList;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

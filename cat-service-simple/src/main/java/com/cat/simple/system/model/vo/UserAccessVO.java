package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 当前用户按端访问权限快照（不含 superAdmin 字段，前端零超管感知）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "当前用户访问权限快照")
public class UserAccessVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "所属端（ADMIN/FRONT）")
    private String scope;

    @Schema(description = "侧边栏导航菜单树（已裁剪空目录）")
    private List<PermissionNavTreeVO> menus = new ArrayList<>();

    @Schema(description = "已授权路由列表（MENU + ROUTE）")
    private List<PermissionRouteVO> routes = new ArrayList<>();

    @Schema(description = "已授权操作权限码集合")
    private List<String> actionCodes = new ArrayList<>();

}

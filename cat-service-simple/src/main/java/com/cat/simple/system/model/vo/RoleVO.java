package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 角色视图对象
 */
@Data
@Schema(description = "角色视图对象")
public class RoleVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "角色 ID")
    private Integer id;

    @Schema(description = "角色名称")
    private String name;

    @Schema(description = "后台管理权限（0-否，1-是）")
    private String admin;

    @Schema(description = "是否系统内置角色（内置角色禁止删除）")
    private boolean builtIn;

    @Schema(description = "权限配置是否只读（系统全权限角色置灰权限/API/admin 开关，仅允许改名）")
    private boolean permissionReadonly;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

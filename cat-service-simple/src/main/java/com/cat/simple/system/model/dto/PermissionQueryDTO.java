package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 权限资源分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "权限资源分页查询入参")
public class PermissionQueryDTO extends PageQuery {

    @Schema(description = "所属端（ADMIN/FRONT）", example = "ADMIN")
    private String scope;

    @Schema(description = "节点类型（DIR/MENU/ROUTE/ACTION）")
    private String type;

    @Schema(description = "状态（1-启用，0-停用）")
    private String status;

    @Schema(description = "访问策略（ROLE/LOGIN/PUBLIC）")
    private String accessMode;

}

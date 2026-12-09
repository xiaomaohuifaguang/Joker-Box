package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 用户分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "用户分页查询入参")
public class UserQueryDTO extends PageQuery {

    @Schema(description = "角色 ID")
    private Integer roleId;

    @Schema(description = "机构 ID")
    private Integer orgId;

}

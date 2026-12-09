package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 菜单分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "菜单分页查询入参")
public class MenuQueryDTO extends PageQuery {

    @Schema(description = "菜单类型（-1 后台，-2 前台）", example = "-1")
    private Integer menuType;

}

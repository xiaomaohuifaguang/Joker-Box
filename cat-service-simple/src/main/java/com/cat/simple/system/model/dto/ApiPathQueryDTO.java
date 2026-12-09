package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * API 路径分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "API 路径分页查询入参")
public class ApiPathQueryDTO extends PageQuery {

    @Schema(description = "角色 ID（筛选指定角色可访问的接口）")
    private Integer roleId;

    @Schema(description = "服务名称")
    private String server;

    @Schema(description = "分组名称")
    private String groupName;

}

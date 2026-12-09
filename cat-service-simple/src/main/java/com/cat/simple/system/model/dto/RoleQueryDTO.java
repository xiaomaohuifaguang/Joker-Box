package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 角色分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "角色分页查询入参")
public class RoleQueryDTO extends PageQuery {
}

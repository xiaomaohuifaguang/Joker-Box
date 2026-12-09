package com.cat.simple.system.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 组织机构分页查询入参
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "组织机构分页查询入参")
public class OrgQueryDTO extends PageQuery {

    @Schema(description = "父级机构 ID（不传默认查根节点 -1 下机构）", example = "-1")
    private Integer parentId;

}

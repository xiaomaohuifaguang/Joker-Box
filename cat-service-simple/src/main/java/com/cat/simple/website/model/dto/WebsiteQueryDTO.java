package com.cat.simple.website.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

/**
 * 网站收藏分页查询入参
 */
@Data
@Accessors(chain = true)
@EqualsAndHashCode(callSuper = true)
@Schema(description = "网站收藏分页查询入参")
public class WebsiteQueryDTO extends PageQuery {

    @Schema(description = "分组名称（精确匹配）")
    private String groupName;

}

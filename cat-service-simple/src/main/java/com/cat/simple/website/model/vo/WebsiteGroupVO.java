package com.cat.simple.website.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.util.List;

/**
 * 网站收藏分组视图
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "网站收藏分组视图")
public class WebsiteGroupVO {

    @Schema(description = "分组名称")
    private String groupName;

    @Schema(description = "该分组下的网站列表")
    private List<WebsiteVO> child;

}

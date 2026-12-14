package com.cat.simple.website.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * 网站收藏响应视图
 */
@Data
@Accessors(chain = true)
@Schema(description = "网站收藏信息")
public class WebsiteVO {

    @Schema(description = "主键 ID")
    private Integer id;

    @Schema(description = "分组名称")
    private String groupName;

    @Schema(description = "网站地址")
    private String url;

    @Schema(description = "网站标题")
    private String title;

    @Schema(description = "网站简介")
    private String description;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

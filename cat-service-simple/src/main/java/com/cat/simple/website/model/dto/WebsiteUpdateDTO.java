package com.cat.simple.website.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 修改网站收藏入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改网站收藏入参")
public class WebsiteUpdateDTO {

    @NotNull(message = "网站收藏 ID 不能为空")
    @Schema(description = "网站收藏 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @Size(max = 64, message = "分组名称长度不能超过 64 个字符")
    @Schema(description = "分组名称（留空默认归入“默认”）")
    private String groupName;

    @NotBlank(message = "网站地址不能为空")
    @Size(max = 500, message = "网站地址长度不能超过 500 个字符")
    @Schema(description = "网站地址", requiredMode = Schema.RequiredMode.REQUIRED)
    private String url;

    @NotBlank(message = "网站标题不能为空")
    @Size(max = 128, message = "网站标题长度不能超过 128 个字符")
    @Schema(description = "网站标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 500, message = "网站简介长度不能超过 500 个字符")
    @Schema(description = "网站简介")
    private String description;

}

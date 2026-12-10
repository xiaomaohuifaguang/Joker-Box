package com.cat.simple.gandashi.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新增干大事帖子请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "新增干大事帖子请求参数")
public class GanDaShiPostCreateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "帖子标题（留空默认为“无标题”）")
    private String title;

    @NotBlank(message = "帖子内容不能为空")
    @Schema(description = "帖子富文本/Markdown 内容", requiredMode = Schema.RequiredMode.REQUIRED)
    private String content;

    @Schema(description = "帖子纯文本内容（用于自动生成摘要与全文/向量检索）")
    private String text;

}

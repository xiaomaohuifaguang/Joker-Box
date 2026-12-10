package com.cat.simple.gandashi.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新增干大事帖子评论请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "新增干大事帖子评论请求参数")
public class GanDaShiCommentCreateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "帖子 ID 不能为空")
    @Schema(description = "所属帖子 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String postId;

    @Schema(description = "一级主评论 ID（发表一级评论时留空）")
    private String parentId;

    @Schema(description = "被回复评论 ID（二级回复指定对象时传入）")
    private String replayId;

    @NotBlank(message = "评论内容不能为空")
    @Schema(description = "评论正文", requiredMode = Schema.RequiredMode.REQUIRED)
    private String comment;

}

package com.cat.simple.gandashi.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 干大事帖子评论视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "干大事帖子评论视图对象")
public class GanDaShiCommentVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "评论 ID")
    private Integer id;

    @Schema(description = "所属帖子 ID")
    private String postId;

    @Schema(description = "一级主评论 ID")
    private String parentId;

    @Schema(description = "被回复评论 ID")
    private String replayId;

    @Schema(description = "被回复评论人昵称")
    private String replayName;

    @Schema(description = "评论内容")
    private String comment;

    @Schema(description = "评论人用户 ID")
    private String createBy;

    @Schema(description = "评论人昵称")
    private String createByName;

    @Schema(description = "评论时间")
    private LocalDateTime createTime;

    @Schema(description = "二级回复数量")
    private Integer replayCount;

}

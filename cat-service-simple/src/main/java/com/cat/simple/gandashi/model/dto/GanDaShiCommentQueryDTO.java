package com.cat.simple.gandashi.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 干大事帖子评论分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "干大事帖子评论分页查询参数")
public class GanDaShiCommentQueryDTO extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "所属帖子 ID")
    private String postId;

    @Schema(description = "一级主评论 ID（为空查询一级评论列表，非空查询该主评下的二级回复列表）")
    private String parentId;

}

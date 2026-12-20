package com.cat.simple.gandashi.model.dto;

import com.cat.common.model.page.CursorQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 干大事帖子评论游标分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "干大事帖子评论游标分页查询参数")
public class GanDaShiCommentCursorQueryDTO extends CursorQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "所属帖子 ID")
    private String postId;

    @Schema(description = "一级主评论 ID（为空查询一级主评倒序游标，非空查询该主评下二级回复正序游标）")
    private String parentId;

}

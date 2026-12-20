package com.cat.simple.gandashi.model.dto;

import com.cat.common.model.page.CursorQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 干大事帖子游标分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "干大事帖子游标分页查询参数")
public class GanDaShiPostCursorQueryDTO extends CursorQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "按创建人用户名精确筛选")
    private String createUsername;

    @Schema(description = "按创建人用户 ID 精确筛选")
    private String userId;

}

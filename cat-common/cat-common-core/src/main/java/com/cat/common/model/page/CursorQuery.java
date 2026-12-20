package com.cat.common.model.page;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 通用游标分页查询入参（业务游标查询 DTO 可继承此类）。
 * <p>
 * 适用于聊天消息流、社区信息流、OpenSearch {@code search_after} 深分页等无需跳页但要求零重复、高性能翻页的场景。
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@Schema(description = "通用游标分页查询参数")
public class CursorQuery implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    @Schema(description = "游标令牌（首次查询不传；后续翻页原样回传上次响应的 nextCursor）")
    protected String cursor;

    @Schema(description = "每页条数（1~100，默认 20）", example = "20", defaultValue = "20")
    protected int size = DEFAULT_SIZE;

    @Schema(description = "通用搜索关键字")
    protected String search;

    /**
     * 规范化后的页大小（限制在 1 ~ MAX_SIZE，防止传入非法或超大 size）
     */
    @JsonIgnore
    @Schema(hidden = true)
    public int getSafeSize() {
        if (size < 1) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }

    /**
     * 是否携带有效游标令牌
     */
    @JsonIgnore
    @Schema(hidden = true)
    public boolean hasCursor() {
        return cursor != null && !cursor.isBlank();
    }

}

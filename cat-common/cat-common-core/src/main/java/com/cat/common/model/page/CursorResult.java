package com.cat.common.model.page;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * 统一游标分页出参（与持久层及检索引擎解耦）。
 * <p>
 * 与 {@link PageResult} 对称，适用于 MySQL Keyset 游标分页、OpenSearch {@code search_after} 深分页及聊天消息流等场景；
 * 无数据时 {@code records} 始终为空列表 {@code []}（绝不返回 {@code null}）。
 */
@Data
@NoArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "游标分页响应结果")
public class CursorResult<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "当前页数据列表（无数据时为空数组）")
    private List<T> records;

    @Schema(description = "是否还有下一页数据")
    private boolean hasMore;

    @Schema(description = "下一页游标令牌（无更多数据时为空）")
    private String nextCursor;

    @Schema(description = "本次查询页大小")
    private int size;

    public CursorResult(List<T> records, boolean hasMore, String nextCursor, int size) {
        this.records = records == null ? Collections.emptyList() : records;
        this.hasMore = hasMore;
        this.nextCursor = hasMore ? nextCursor : null;
        this.size = size;
    }

    public static <T> CursorResult<T> of(List<T> records, boolean hasMore, String nextCursor, int size) {
        return new CursorResult<>(records, hasMore, nextCursor, size);
    }

    public static <T> CursorResult<T> empty(int size) {
        return new CursorResult<>(Collections.emptyList(), false, null, size);
    }

    public static <T> CursorResult<T> empty(CursorQuery query) {
        if (query == null) {
            return empty(CursorQuery.DEFAULT_SIZE);
        }
        return empty(query.getSafeSize());
    }

    /**
     * 转换游标分页记录类型（如 Entity / Document -> VO）
     */
    public <R> CursorResult<R> map(Function<T, R> converter) {
        List<R> converted = this.records == null
                ? Collections.emptyList()
                : this.records.stream().map(converter).toList();
        return new CursorResult<>(converted, this.hasMore, this.nextCursor, this.size);
    }

}

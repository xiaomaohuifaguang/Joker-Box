package com.cat.common.model.page;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * 统一分页出参（与持久层框架解耦）
 */
@Data
@NoArgsConstructor
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "分页响应结果")
public class PageResult<T> implements Serializable {

    @Schema(description = "当前页数据列表")
    private List<T> records;

    @Schema(description = "总记录数")
    private long total;

    @Schema(description = "每页条数")
    private long size;

    @Schema(description = "当前页码")
    private long current;

    @Schema(description = "总页数")
    private long pages;

    public PageResult(List<T> records, long total, long current, long size) {
        this.records = records == null ? Collections.emptyList() : records;
        this.total = total;
        this.current = current;
        this.size = size;
        this.pages = size > 0 ? (total + size - 1) / size : 0;
    }

    public static <T> PageResult<T> of(List<T> records, long total, long current, long size) {
        return new PageResult<>(records, total, current, size);
    }

    public static <T> PageResult<T> empty(long current, long size) {
        return new PageResult<>(Collections.emptyList(), 0L, current, size);
    }

    public static <T> PageResult<T> empty(PageQuery query) {
        if (query == null) {
            return empty(PageQuery.DEFAULT_CURRENT, PageQuery.DEFAULT_SIZE);
        }
        return empty(query.getSafeCurrent(), query.getSafeSize());
    }

    /**
     * 转换分页记录类型（如 Entity -> VO）
     */
    public <R> PageResult<R> map(Function<T, R> converter) {
        List<R> converted = this.records == null
                ? Collections.emptyList()
                : this.records.stream().map(converter).toList();
        return new PageResult<>(converted, this.total, this.current, this.size);
    }

}

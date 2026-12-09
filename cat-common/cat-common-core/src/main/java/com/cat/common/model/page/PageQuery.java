package com.cat.common.model.page;

import com.fasterxml.jackson.annotation.JsonIgnore;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serializable;

/**
 * 通用分页查询入参（业务查询 DTO 可继承此类）
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@Schema(description = "通用分页查询参数")
public class PageQuery implements Serializable {

    public static final long DEFAULT_CURRENT = 1L;
    public static final long DEFAULT_SIZE = 10L;
    public static final long MAX_SIZE = 100L;

    @Schema(description = "每页条数（1~100，默认 10）", example = "10", defaultValue = "10")
    protected long size = DEFAULT_SIZE;

    @Schema(description = "当前页码（从 1 开始，默认 1）", example = "1", defaultValue = "1")
    protected long current = DEFAULT_CURRENT;

    @Schema(description = "通用搜索关键字")
    protected String search;

    /**
     * 规范化后的页码（至少为 1）
     */
    @JsonIgnore
    @Schema(hidden = true)
    public long getSafeCurrent() {
        return current < 1 ? DEFAULT_CURRENT : current;
    }

    /**
     * 规范化后的页大小（限制在 1 ~ MAX_SIZE，防止传入超大 size）
     */
    @JsonIgnore
    @Schema(hidden = true)
    public long getSafeSize() {
        if (size < 1) {
            return DEFAULT_SIZE;
        }
        return Math.min(size, MAX_SIZE);
    }

}

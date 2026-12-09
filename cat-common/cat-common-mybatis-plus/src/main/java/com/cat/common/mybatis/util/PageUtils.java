package com.cat.common.mybatis.util;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;

import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * MyBatis-Plus 与统一分页模型（{@link PageQuery} / {@link PageResult}）之间的桥接工具
 */
public final class PageUtils {

    private PageUtils() {
    }

    /**
     * 将通用分页入参转为 MyBatis-Plus 的 Page 对象
     */
    public static <T> Page<T> toPage(PageQuery query) {
        if (query == null) {
            return new Page<>(PageQuery.DEFAULT_CURRENT, PageQuery.DEFAULT_SIZE);
        }
        return new Page<>(query.getSafeCurrent(), query.getSafeSize());
    }

    /**
     * 将 MyBatis-Plus 分页结果转为统一 PageResult
     */
    public static <T> PageResult<T> toPageResult(IPage<T> page) {
        return PageResult.of(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    /**
     * 将 MyBatis-Plus 分页结果转为统一 PageResult，并顺带完成 Entity -> VO 转换
     */
    public static <T, R> PageResult<R> toPageResult(IPage<T> page, Function<T, R> converter) {
        List<R> records = page.getRecords() == null
                ? Collections.emptyList()
                : page.getRecords().stream().map(converter).toList();
        return PageResult.of(records, page.getTotal(), page.getCurrent(), page.getSize());
    }

}

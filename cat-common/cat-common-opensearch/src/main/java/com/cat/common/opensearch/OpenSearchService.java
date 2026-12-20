package com.cat.common.opensearch;

import com.cat.common.model.page.CursorQuery;
import com.cat.common.model.page.CursorResult;
import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.search.SourceConfig;

/**
 * OpenSearch 高频操作统一封装接口。
 * <p>
 * 所有接收 {@code indexName} 参数的方法都会自动通过 {@link #makeIndexName(String)} 拼接配置前缀；
 * 需要执行 KNN 向量检索、Hybrid 联合检索、聚合或 Bulk 批处理等原生高级能力时，可通过 {@link #getClient()} 获取底层客户端。
 */
public interface OpenSearchService {

    /**
     * 为逻辑索引名拼接统一前缀（{@code cat.opensearch.index-prefix}）
     *
     * @param indexName 逻辑索引名（非空）
     * @return 完整物理索引名
     */
    String makeIndexName(String indexName);

    /**
     * 写入或覆盖文档（默认异步刷新，避免高频写入压垮分片刷新）
     *
     * @param indexName 逻辑索引名
     * @param id        文档 ID
     * @param document  文档对象
     * @return 写入结果为 Created 或 Updated 时返回 true
     */
    default <T> boolean index(String indexName, String id, T document) {
        return index(indexName, id, document, null);
    }

    /**
     * 写入或覆盖文档，并显式指定刷新策略（例如 {@link Refresh#True} 保证立即可见）
     *
     * @param indexName 逻辑索引名
     * @param id        文档 ID
     * @param document  文档对象
     * @param refresh   刷新策略（可为 null，沿用服务端默认）
     * @return 写入结果为 Created 或 Updated 时返回 true
     */
    <T> boolean index(String indexName, String id, T document, Refresh refresh);

    /**
     * 局部更新文档（仅更新非空字段，默认异步刷新）
     *
     * @param indexName       逻辑索引名
     * @param id              文档 ID
     * @param partialDocument 局部更新文档
     * @param clazz           文档目标类型
     * @return 结果为 Updated 或 NoOp 时均返回 true
     */
    default <T> boolean update(String indexName, String id, T partialDocument, Class<T> clazz) {
        return update(indexName, id, partialDocument, clazz, null);
    }

    /**
     * 局部更新文档，并显式指定刷新策略
     *
     * @param indexName       逻辑索引名
     * @param id              文档 ID
     * @param partialDocument 局部更新文档
     * @param clazz           文档目标类型
     * @param refresh         刷新策略（可为 null）
     * @return 结果为 Updated 或 NoOp 时均返回 true
     */
    <T> boolean update(String indexName, String id, T partialDocument, Class<T> clazz, Refresh refresh);

    /**
     * 按 ID 删除文档（默认异步刷新）
     *
     * @param indexName 逻辑索引名
     * @param id        文档 ID
     * @return 实际删除成功返回 true；文档不存在（NotFound）返回 false
     */
    default boolean delete(String indexName, String id) {
        return delete(indexName, id, null);
    }

    /**
     * 按 ID 删除文档并指定刷新策略
     *
     * @param indexName 逻辑索引名
     * @param id        文档 ID
     * @param refresh   刷新策略（可为 null）
     * @return 实际删除成功返回 true；文档不存在返回 false
     */
    boolean delete(String indexName, String id, Refresh refresh);

    /**
     * 按 ID 获取单个文档
     *
     * @param indexName 逻辑索引名
     * @param id        文档 ID
     * @param clazz     文档目标类型
     * @return 命中时返回文档对象，未命中返回 null
     */
    <T> T get(String indexName, String id, Class<T> clazz);

    /**
     * 判断指定逻辑索引是否已存在
     *
     * @param indexName 逻辑索引名
     * @return 存在返回 true
     */
    boolean indexExists(String indexName);

    /**
     * 通用分页检索（自动对接平台统一 {@link PageQuery} 与 {@link PageResult}）
     *
     * @param indexName    逻辑索引名
     * @param pageQuery    分页参数（为 null 时使用默认第 1 页、每页 10 条）
     * @param query        检索条件（为 null 时自动使用 match_all）
     * @param sourceConfig 字段裁剪配置（可为 null，如排除大体积向量字段）
     * @param clazz        文档反序列化类型
     * @param sortOptions  排序条件（可变参数，可为空）
     * @return 统一分页响应
     */
    <T> PageResult<T> searchPage(String indexName,
                                 PageQuery pageQuery,
                                 Query query,
                                 SourceConfig sourceConfig,
                                 Class<T> clazz,
                                 SortOptions... sortOptions);

    /**
     * 游标深分页检索（基于 OpenSearch 原生 {@code search_after}，突破 10000 条 {@code max_result_window} 限制）。
     * <p>
     * 调用方必须提供至少一个确定性排序字段（推荐以唯一主键作为最终兜底排序键），
     * 方法内部自动多查 1 条判定 {@code hasMore} 并关闭 {@code track_total_hits} 提升大数据量检索性能。
     *
     * @param indexName    逻辑索引名
     * @param cursorQuery  游标分页参数（为 null 时默认取首屏 20 条）
     * @param query        检索条件（为 null 时自动使用 match_all）
     * @param sourceConfig 字段裁剪配置（可为 null）
     * @param clazz        文档反序列化类型
     * @param sortOptions  稳定排序条件（必填，最后一个建议为唯一键如 {@code id}）
     * @return 统一游标分页响应
     */
    <T> CursorResult<T> searchCursor(String indexName,
                                     CursorQuery cursorQuery,
                                     Query query,
                                     SourceConfig sourceConfig,
                                     Class<T> clazz,
                                     SortOptions... sortOptions);

    /**
     * 获取底层原生 {@link OpenSearchClient}（用于 KNN、Hybrid、聚合、Bulk 等原生高级检索场景）
     */
    OpenSearchClient getClient();

}

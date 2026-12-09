package com.cat.common.cache;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 统一缓存服务接口（屏蔽底层缓存中间件，便于后续切换实现）
 */
public interface CacheService {

    /* ========== String / Object ========== */

    void set(String key, Object value);

    default void set(String key, Object value, long expireSeconds) {
        set(key, value, Duration.ofSeconds(expireSeconds));
    }

    void set(String key, Object value, Duration timeout);

    <T> T get(String key, Class<T> clazz);

    <T> List<T> getList(String key, Class<T> elementClass);

    boolean delete(String key);

    boolean hasKey(String key);

    default boolean expire(String key, long expireSeconds) {
        return expire(key, Duration.ofSeconds(expireSeconds));
    }

    boolean expire(String key, Duration timeout);

    /**
     * 获取剩余过期时间（单位：秒）
     */
    Long getExpire(String key);

    default long increment(String key) {
        return increment(key, 1L);
    }

    long increment(String key, long delta);

    /* ========== Hash ========== */

    void hSet(String key, String field, Object value);

    <T> T hGet(String key, String field, Class<T> clazz);

    Map<String, Object> hGetAll(String key);

    void hDelete(String key, String... fields);

    boolean hHasKey(String key, String field);

    /* ========== ZSet（有序集合） ========== */

    boolean zAdd(String key, Object value, double score);

    Double zScore(String key, Object value);

    long zRemove(String key, Object... values);

    long zCard(String key);

    long zRemoveRangeByScore(String key, double min, double max);

    long zRemoveRange(String key, long start, long end);

    /* ========== 基于 CacheKey 规范的便捷方法（自动携带 TTL 与动态后缀拼接） ========== */

    default void set(CacheKey cacheKey, Object value, Object... keyArgs) {
        if (cacheKey.ttl() == null) {
            set(cacheKey.key(keyArgs), value);
        } else {
            set(cacheKey.key(keyArgs), value, cacheKey.ttl());
        }
    }

    default <T> T get(CacheKey cacheKey, Class<T> clazz, Object... keyArgs) {
        return get(cacheKey.key(keyArgs), clazz);
    }

    default <T> List<T> getList(CacheKey cacheKey, Class<T> elementClass, Object... keyArgs) {
        return getList(cacheKey.key(keyArgs), elementClass);
    }

    default boolean delete(CacheKey cacheKey, Object... keyArgs) {
        return delete(cacheKey.key(keyArgs));
    }

    default boolean hasKey(CacheKey cacheKey, Object... keyArgs) {
        return hasKey(cacheKey.key(keyArgs));
    }

    /* ========== 防击穿 + 空值短缓存 + 随机抖动回源 ========== */

    /**
     * 查询缓存，未命中时通过「本机 Single-Flight + 分布式锁 + 双重检查」安全回源并写缓存。
     * <p>
     * 约定：
     * <ul>
     *   <li>当 {@code loader} 返回 {@code null} 时，内部会写入短 TTL 的空值标记以防穿透；
     *       因此对应数据在<b>新增（insert）或恢复</b>时也必须在事务提交后（afterCommit）删除对应缓存 key，
     *       不能仅在 update/delete 时删除。</li>
     *   <li>正常回源写入缓存时会自动对较长 TTL（默认 >= 60s）增加 0 ~ +10% 随机抖动以防雪崩；
     *       普通 {@link #set} 仍严格按精准 TTL 写入。</li>
     * </ul>
     *
     * @param key     业务 Key
     * @param clazz   返回值类型
     * @param timeout 缓存过期时间（业务侧必须指定有限正数 TTL，禁止写入永不过期 Key）
     * @param loader  回源加载函数
     */
    <T> T getOrLoad(String key, Class<T> clazz, Duration timeout, Supplier<T> loader);

    /**
     * 列表版缓存回源。空列表 {@code []} 视为合法结果按正常 {@code timeout} 缓存，仅 {@code null} 走空值短缓存逻辑。
     */
    <T> List<T> getListOrLoad(String key, Class<T> elementClass, Duration timeout, Supplier<List<T>> loader);

    default <T> T getOrLoad(CacheKey cacheKey, Class<T> clazz, Supplier<T> loader) {
        return getOrLoad(cacheKey.prefix(), clazz, cacheKey.ttl(), loader);
    }

    default <T> List<T> getListOrLoad(CacheKey cacheKey, Class<T> elementClass, Supplier<List<T>> loader) {
        return getListOrLoad(cacheKey.prefix(), elementClass, cacheKey.ttl(), loader);
    }

}

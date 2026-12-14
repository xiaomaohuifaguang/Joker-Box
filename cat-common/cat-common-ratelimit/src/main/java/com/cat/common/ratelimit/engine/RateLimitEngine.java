package com.cat.common.ratelimit.engine;

import com.cat.common.ratelimit.model.RateLimitDecision;
import com.cat.common.ratelimit.model.RateLimitRule;

/**
 * 限流算法执行引擎接口（Redis Lua 分布式引擎与本地内存引擎均实现此契约）
 */
public interface RateLimitEngine {

    /**
     * 尝试为指定完整限流键扣减 {@code requested} 个配额
     *
     * @param key       已规范化的完整业务限流键（不含引擎内部前缀）
     * @param rule      生效限流规则
     * @param requested 本次扣减配额数（>= 1）
     * @return 判定结果
     */
    RateLimitDecision tryAcquire(String key, RateLimitRule rule, long requested);

}

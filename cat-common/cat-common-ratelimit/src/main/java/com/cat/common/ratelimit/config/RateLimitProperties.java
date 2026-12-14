package com.cat.common.ratelimit.config;

import com.cat.common.ratelimit.enums.FallbackStrategy;
import com.cat.common.ratelimit.enums.LimitDimension;
import com.cat.common.ratelimit.enums.RateLimitAlgorithm;
import com.cat.common.ratelimit.enums.RateLimitMode;
import com.cat.common.ratelimit.model.RateLimitRule;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 限流底座配置属性（统一前缀 {@code cat.ratelimit}）
 */
@Data
@ConfigurationProperties(prefix = "cat.ratelimit")
public class RateLimitProperties {

    /**
     * 总开关（设为 {@code false} 时不注册拦截器与限流切面，编程式调用直接放行）
     */
    private boolean enabled = true;

    /**
     * 运行模式：默认 {@code REDIS}（检测到 StringRedisTemplate 时走 Lua 原子脚本，否则回退本地），设为 {@code LOCAL} 强制单机内存限流
     */
    private RateLimitMode mode = RateLimitMode.REDIS;

    /**
     * Redis 异常或熔断时的默认降级策略（仅接受 LOCAL / ALLOW / DENY，若误配 DEFAULT 自动按 LOCAL 处理）
     */
    private FallbackStrategy defaultFallback = FallbackStrategy.LOCAL;

    /**
     * 触发限流时的默认提示文案
     */
    private String defaultMessage = "请求过于频繁，请稍后再试";

    /**
     * 是否在 HTTP 响应中回写 {@code X-RateLimit-Limit / Remaining / Reset} 响应头
     */
    private boolean writeHeaders = true;

    /**
     * 是否信任反向代理头（{@code X-Forwarded-For} / {@code X-Real-IP}）。
     * 默认 {@code false} 直接使用 {@code remoteAddr}，防止公网客户端伪造代理头绕过 IP 限流；
     * 仅在服务位于可信 Nginx/网关之后且网关覆盖该头时开启。
     */
    private boolean trustProxyHeaders = false;

    /**
     * IP 白名单（命中时跳过全部维度限流，如内网探针或压测白名单 IP）
     */
    private List<String> whitelistIps = new ArrayList<>();

    /**
     * 本地内存限流引擎允许保存的最大 Key 数量上限（防高基数维度导致 OOM）
     */
    private int maxLocalKeys = 100_000;

    /**
     * 限频告警日志间隔秒数（防限流风暴或 Redis 故障刷爆磁盘日志）
     */
    private long logIntervalSeconds = 10L;

    /**
     * Redis 轻量熔断器配置
     */
    private CircuitBreaker circuitBreaker = new CircuitBreaker();

    /**
     * HTTP 路径/全局兜底限流规则列表（由 {@code RateLimitInterceptor} 执行，与方法注解默认叠加；
     * 若目标方法标注了 {@code @RateLimit(ignoreGlobal = true)} 则跳过本列表）
     */
    private List<GlobalRule> globalRules = new ArrayList<>();

    /**
     * 按规则名称覆写注解或编程式规则参数（YAML 优先级高于代码内默认值，支持动态调大/调小或 {@code enabled=false} 关闭）
     */
    private Map<String, RuleOverride> overrides = new LinkedHashMap<>();

    /**
     * Redis 熔断器配置
     */
    @Data
    public static class CircuitBreaker {

        /**
         * 连续失败达到该次数后打开熔断
         */
        private int failureThreshold = 5;

        /**
         * 熔断打开持续秒数（到期后进入半开单探针恢复）
         */
        private long openSeconds = 15L;
    }

    /**
     * HTTP 路径/全局兜底限流规则项
     */
    @Data
    public static class GlobalRule {

        /**
         * 规则唯一名称（拼入 Redis Key，用于多规则隔离与监控标识）
         */
        private String name = "global-default";

        /**
         * 单条规则独立开关
         */
        private boolean enabled = true;

        /**
         * 匹配的 Ant 路径列表（默认全路径）
         */
        private List<String> pathPatterns = new ArrayList<>(List.of("/**"));

        /**
         * 排除的 Ant 路径列表（底座还会默认放行 Swagger/Knife4j/Actuator 健康检查）
         */
        private List<String> excludePatterns = new ArrayList<>();

        /**
         * 匹配的 HTTP 方法列表（为空表示全部方法，如 {@code ["POST", "PUT"]}）
         */
        private List<String> httpMethods = new ArrayList<>();

        /**
         * 限流维度（支持 GLOBAL / IP / USER / USER_OR_IP / CUSTOM；路径规则不支持 SPEL）
         */
        private LimitDimension dimension = LimitDimension.USER_OR_IP;

        /**
         * 当 {@code dimension = CUSTOM} 时指定的 {@code RateLimitKeyResolver} Bean 名称
         */
        private String key = "";

        /**
         * 单个时间窗口内允许的请求数
         */
        private long permits = 120L;

        /**
         * 时间窗口时长
         */
        private Duration window = Duration.ofMinutes(1);

        /**
         * 令牌桶突发容量（<= 0 时默认等于 permits）
         */
        private long burstCapacity = 0L;

        /**
         * 限流算法
         */
        private RateLimitAlgorithm algorithm = RateLimitAlgorithm.TOKEN_BUCKET;

        /**
         * Redis 故障时的降级策略
         */
        private FallbackStrategy fallback = FallbackStrategy.DEFAULT;

        /**
         * 是否对管理员豁免
         */
        private boolean skipAdmin = false;

        /**
         * 触发限流时的提示文案（留空跟随全局默认文案）
         */
        private String message = "";

        /**
         * 转为标准化规则对象
         */
        public RateLimitRule toRule() {
            long windowMs = (window == null || window.isZero() || window.isNegative())
                    ? Duration.ofMinutes(1).toMillis()
                    : window.toMillis();
            return new RateLimitRule(name, permits, windowMs, burstCapacity, algorithm, fallback, skipAdmin, message, enabled);
        }
    }

    /**
     * 按规则名称覆写注解/编程式参数（非 null 字段生效，null 沿用代码原值）
     */
    @Data
    public static class RuleOverride {

        /**
         * 设为 {@code false} 可不改代码临时关闭该条限流规则
         */
        private Boolean enabled;

        /**
         * 覆写窗口内配额上限
         */
        private Long permits;

        /**
         * 覆写时间窗口时长
         */
        private Duration window;

        /**
         * 覆写令牌桶突发容量
         */
        private Long burstCapacity;

        /**
         * 覆写限流算法
         */
        private RateLimitAlgorithm algorithm;

        /**
         * 覆写降级策略
         */
        private FallbackStrategy fallback;

        /**
         * 覆写管理员豁免开关
         */
        private Boolean skipAdmin;

        /**
         * 覆写限流提示文案
         */
        private String message;

        /**
         * 将非空覆写字段合并到基础规则上，生成最终生效的不可变规则
         */
        public RateLimitRule merge(RateLimitRule base) {
            boolean finalEnabled = enabled != null ? enabled : base.enabled();
            long finalPermits = (permits != null && permits > 0L) ? permits : base.permits();
            long finalWindowMs = (window != null && !window.isZero() && !window.isNegative())
                    ? window.toMillis() : base.windowMillis();
            long finalBurst = (burstCapacity != null && burstCapacity > 0L)
                    ? burstCapacity
                    : (permits != null && permits > 0L && base.burstCapacity() == base.permits()
                        ? finalPermits : base.burstCapacity());
            RateLimitAlgorithm finalAlgorithm = algorithm != null ? algorithm : base.algorithm();
            FallbackStrategy finalFallback = fallback != null ? fallback : base.fallback();
            boolean finalSkipAdmin = skipAdmin != null ? skipAdmin : base.skipAdmin();
            String finalMessage = (message != null && !message.isBlank()) ? message : base.message();
            return new RateLimitRule(
                    base.name(),
                    finalPermits,
                    finalWindowMs,
                    finalBurst,
                    finalAlgorithm,
                    finalFallback,
                    finalSkipAdmin,
                    finalMessage,
                    finalEnabled
            );
        }
    }

}

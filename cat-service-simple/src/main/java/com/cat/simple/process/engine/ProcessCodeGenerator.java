package com.cat.simple.process.engine;

import com.cat.common.cache.CacheService;
import com.cat.simple.process.constant.ProcessConstants;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/**
 * 流程实例单号生成器（格式：{@code JB-yyyyMMdd-0001}）
 * <p>
 * 严格遵守“禁止永不过期 Key”红线：首次自增或 Key 无过期时间时显式写入 48 小时 TTL。
 * </p>
 */
@Component
@RequiredArgsConstructor
public class ProcessCodeGenerator {

    private static final String PREFIX = "JB";
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyyMMdd");

    private final CacheService cacheService;

    public String generate() {
        String date = LocalDate.now().format(DATE_FMT);
        String key = ProcessConstants.PROCESS_CODE_SEQ.key(date);
        long seq = cacheService.increment(key, 1L);
        if (seq == 1L) {
            cacheService.expire(key, ProcessConstants.PROCESS_CODE_SEQ.ttl());
        }
        return String.format("%s-%s-%04d", PREFIX, date, seq);
    }

}

package com.cat.simple.system.config;

import com.cat.common.security.config.SecurityProperties;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.service.ApiPathService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 当前服务控制器接口路径扫描与同步组件：
 * 基于 {@link RequestMappingHandlerMapping} 扫描接口路径，结合 {@link Tag}/{@link Operation} 与白名单配置全量同步至 {@code cat_api_path}。
 */
@Slf4j
@Component
public class ApiPathScanner {

    private final RequestMappingHandlerMapping handlerMapping;
    private final SecurityProperties securityProperties;
    private final ApiPathSyncProperties syncProperties;
    private final ApiPathService apiPathService;
    private final String serverName;
    private final AntPathMatcher pathMatcher = new AntPathMatcher();

    public ApiPathScanner(@Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping handlerMapping,
                          SecurityProperties securityProperties,
                          ApiPathSyncProperties syncProperties,
                          ApiPathService apiPathService,
                          @Value("${spring.application.name}") String serverName) {
        this.handlerMapping = handlerMapping;
        this.securityProperties = securityProperties;
        this.syncProperties = syncProperties;
        this.apiPathService = apiPathService;
        this.serverName = serverName;
    }

    /**
     * 扫描当前服务符合基础包前缀的控制器接口，按路径去重并提取分组名、接口名与静态白名单标识
     */
    public List<ApiPathSaveDTO> scan() {
        List<String> packagePrefixes = normalizeBasePackages(syncProperties.getBasePackages());
        List<String> whitelist = securityProperties.getWhitelist();

        Map<String, ApiPathSaveDTO> deduplicated = new LinkedHashMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            Class<?> beanType = handler.getBeanType();
            if (!matchesBasePackage(beanType.getName(), packagePrefixes)) {
                continue;
            }

            // getPatternValues 同时兼容 PathPatternParser 与 AntPathMatcher 两种路由匹配策略
            Set<String> patterns = entry.getKey().getPatternValues();
            if (CollectionUtils.isEmpty(patterns)) {
                continue;
            }

            Tag tag = AnnotatedElementUtils.findMergedAnnotation(beanType, Tag.class);
            String groupName = (tag != null && StringUtils.hasText(tag.name()))
                    ? tag.name().trim()
                    : beanType.getSimpleName();

            Operation operation = AnnotatedElementUtils.findMergedAnnotation(handler.getMethod(), Operation.class);
            String name = (operation != null && StringUtils.hasText(operation.summary()))
                    ? operation.summary().trim()
                    : handler.getMethod().getName();

            for (String path : patterns) {
                if (!StringUtils.hasText(path)) {
                    continue;
                }
                boolean isWhiteList = matchesWhitelist(path, whitelist);
                ApiPathSaveDTO existing = deduplicated.get(path);
                if (existing == null) {
                    ApiPathSaveDTO dto = new ApiPathSaveDTO();
                    dto.setPath(path);
                    dto.setGroupName(groupName);
                    dto.setName(name);
                    dto.setWhiteList(isWhiteList ? "1" : "0");
                    deduplicated.put(path, dto);
                } else if (isWhiteList) {
                    existing.setWhiteList("1");
                }
            }
        }
        return new ArrayList<>(deduplicated.values());
    }

    /**
     * 扫描并全量同步当前服务接口路径至数据库，返回本次同步的接口条数
     */
    public int syncCurrentServer() {
        long startMillis = System.currentTimeMillis();
        List<ApiPathSaveDTO> scanned = scan();
        apiPathService.saveBatch(serverName, scanned);
        log.info("API 路径同步完成 [server={}, count={}, cost={}ms]",
                serverName, scanned.size(), System.currentTimeMillis() - startMillis);
        return scanned.size();
    }

    private List<String> normalizeBasePackages(List<String> rawPackages) {
        if (CollectionUtils.isEmpty(rawPackages)) {
            return List.of();
        }
        List<String> normalized = new ArrayList<>(rawPackages.size());
        for (String pkg : rawPackages) {
            if (StringUtils.hasText(pkg)) {
                String trimmed = pkg.trim();
                normalized.add(trimmed.endsWith(".") ? trimmed : trimmed + ".");
            }
        }
        return normalized;
    }

    private boolean matchesBasePackage(String className, List<String> packagePrefixes) {
        if (packagePrefixes.isEmpty()) {
            return true;
        }
        for (String prefix : packagePrefixes) {
            if (className.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    private boolean matchesWhitelist(String path, List<String> whitelist) {
        if (CollectionUtils.isEmpty(whitelist)) {
            return false;
        }
        for (String pattern : whitelist) {
            if (StringUtils.hasText(pattern) && pathMatcher.match(pattern.trim(), path)) {
                return true;
            }
        }
        return false;
    }

}

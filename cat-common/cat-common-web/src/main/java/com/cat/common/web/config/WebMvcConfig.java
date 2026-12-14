package com.cat.common.web.config;

import com.cat.common.exception.RateLimitException;
import com.cat.common.web.filter.TraceIdFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Spring MVC 通用配置（不加 @EnableWebMvc，保留 Spring Boot 默认静态资源与自动配置）
 */
public class WebMvcConfig implements WebMvcConfigurer {

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedMethods("*")
                .allowedHeaders("*")
                .exposedHeaders(
                        TraceIdFilter.HEADER_NAME,
                        HttpHeaders.CONTENT_DISPOSITION,
                        RateLimitException.HEADER_LIMIT,
                        RateLimitException.HEADER_REMAINING,
                        RateLimitException.HEADER_RESET,
                        RateLimitException.HEADER_RETRY_AFTER
                )
                .allowCredentials(true)
                .maxAge(3600);
    }

}

package com.cat.common.doc.config;

import com.fasterxml.jackson.databind.JavaType;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Contact;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.jspecify.annotations.NonNull;
import org.springdoc.core.customizers.PropertyCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;

/**
 * Knife4j / OpenAPI 3 自动配置
 */
@AutoConfiguration
@ConditionalOnClass(OpenAPI.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(DocProperties.class)
public class DocAutoConfiguration {

    private static final String BEARER_SCHEME_NAME = HttpHeaders.AUTHORIZATION;
    private static final String API_KEY_SCHEME_NAME = "X-API-Key";

    @Bean
    @ConditionalOnMissingBean
    public OpenAPI catOpenApi(DocProperties properties) {
        Info info = new Info()
                .title(properties.getTitle())
                .description(properties.getDescription())
                .version(properties.getVersion());

        if (StringUtils.hasText(properties.getContactName())
                || StringUtils.hasText(properties.getContactEmail())
                || StringUtils.hasText(properties.getContactUrl())) {
            Contact contact = new Contact();
            if (StringUtils.hasText(properties.getContactName())) {
                contact.name(properties.getContactName());
            }
            if (StringUtils.hasText(properties.getContactUrl())) {
                contact.url(properties.getContactUrl());
            }
            if (StringUtils.hasText(properties.getContactEmail())) {
                contact.email(properties.getContactEmail());
            }
            info.contact(contact);
        }

        SecurityScheme bearerScheme = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("JWT");

        SecurityScheme apiKeyScheme = new SecurityScheme()
                .type(SecurityScheme.Type.APIKEY)
                .in(SecurityScheme.In.HEADER)
                .name(API_KEY_SCHEME_NAME);

        // 拆成两条 SecurityRequirement 表示 OR 关系：支持 Bearer JWT 或 X-API-Key 任选其一
        return new OpenAPI()
                .info(info)
                .components(new Components()
                        .addSecuritySchemes(BEARER_SCHEME_NAME, bearerScheme)
                        .addSecuritySchemes(API_KEY_SCHEME_NAME, apiKeyScheme))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME_NAME))
                .addSecurityItem(new SecurityRequirement().addList(API_KEY_SCHEME_NAME));
    }

    /**
     * 对齐全局 Jackson 序列化规则：
     * 1. LocalDateTime / LocalDate / LocalTime 统一为 yyyy-MM-dd HH:mm:ss 等格式，避免 OpenAPI 默认生成 ISO-8601（带 T/Z）；
     * 2. 包装类型 Long（如手机号/雪花 ID）按 String 输出，基本类型 long（code/timestamp/total/size 等）保持数字。
     */
    @Bean
    @ConditionalOnMissingBean(name = "catSchemaPropertyCustomizer")
    public PropertyCustomizer catSchemaPropertyCustomizer() {
        return (Schema property, AnnotatedType type) -> {
            if (property == null) {
                return null;
            }
            Class<?> rawClass = resolveRawClass(type);
            if (LocalDateTime.class.equals(rawClass)) {
                property.setFormat(null);
                property.setPattern("^\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}$");
                if (property.getExample() == null) {
                    property.setExample("2025-01-01 12:00:00");
                }
            } else if (LocalDate.class.equals(rawClass)) {
                property.setFormat("date");
                if (property.getExample() == null) {
                    property.setExample("2025-01-01");
                }
            } else if (LocalTime.class.equals(rawClass)) {
                property.setFormat(null);
                property.setPattern("^\\d{2}:\\d{2}:\\d{2}$");
                if (property.getExample() == null) {
                    property.setExample("12:00:00");
                }
            } else if (Long.class.equals(rawClass)) {
                // 仅匹配包装类型 Long.class，基本类型 long.class 仍保留 integer(int64)
                property.setType("string");
                property.setTypes(Collections.singleton("string"));
                property.setFormat(null);
            }
            return property;
        };
    }

    private static Class<?> resolveRawClass(AnnotatedType type) {
        if (type == null || type.getType() == null) {
            return null;
        }
        if (type.getType() instanceof JavaType javaType) {
            return javaType.getRawClass();
        }
        if (type.getType() instanceof Class<?> clazz) {
            return clazz;
        }
        return null;
    }

    /**
     * 即使业务服务关闭了默认静态资源映射（spring.web.resources.add-mappings=false），
     * 也保证 Knife4j 的 doc.html 与 webjars 可正常访问。
     */
    @Bean
    public WebMvcConfigurer docResourceConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void addResourceHandlers(@NonNull ResourceHandlerRegistry registry) {
                registry.addResourceHandler("/doc.html")
                        .addResourceLocations("classpath:/META-INF/resources/");
                registry.addResourceHandler("/webjars/**")
                        .addResourceLocations("classpath:/META-INF/resources/webjars/");
                registry.addResourceHandler("/favicon.ico")
                        .addResourceLocations("classpath:/META-INF/resources/", "classpath:/static/");
            }
        };
    }

}

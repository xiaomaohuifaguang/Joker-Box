package com.cat.common.doc.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.PropertyCustomizer;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.mock.web.MockServletContext;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * cat-common-doc OpenAPI 3.1 元信息与 Schema 序列化对齐 L1 单元测试
 */
@DisplayName("cat-common-doc 单元测试")
class DocAutoConfigurationTest {

    private final DocAutoConfiguration config = new DocAutoConfiguration();

    @Test
    @DisplayName("catOpenApi 应配置 Bearer/API-Key 两种 OR 鉴权方案，且空白 Contact 不写入 OAS 3.1")
    void catOpenApiShouldBuildSchemesAndOmitEmptyContact() {
        DocProperties emptyContact = new DocProperties();
        emptyContact.setTitle("Test API");
        emptyContact.setVersion("2.0.0");
        emptyContact.setContactName("");
        emptyContact.setContactUrl("");
        emptyContact.setContactEmail("");

        OpenAPI apiWithoutContact = config.catOpenApi(emptyContact);
        assertThat(apiWithoutContact.getInfo().getTitle()).isEqualTo("Test API");
        assertThat(apiWithoutContact.getInfo().getContact()).isNull();
        assertThat(apiWithoutContact.getComponents().getSecuritySchemes())
                .containsKeys("Authorization", "X-API-Key");
        assertThat(apiWithoutContact.getSecurity()).hasSize(2);

        DocProperties withContact = new DocProperties();
        withContact.setContactName("Cat Team");
        withContact.setContactEmail("dev@example.com");
        withContact.setContactUrl("https://example.com");
        OpenAPI apiWithContact = config.catOpenApi(withContact);
        assertThat(apiWithContact.getInfo().getContact().getName()).isEqualTo("Cat Team");
        assertThat(apiWithContact.getInfo().getContact().getUrl()).isEqualTo("https://example.com");
        assertThat(apiWithContact.getInfo().getContact().getEmail()).isEqualTo("dev@example.com");
    }

    @Test
    @DisplayName("catSchemaPropertyCustomizer 应将时间与包装 Long 对齐 Jackson 规则，同时保留 primitive long 为整数")
    @SuppressWarnings({"rawtypes", "unchecked"})
    void schemaPropertyCustomizerShouldAlignDateTimeAndLongTypes() {
        PropertyCustomizer customizer = config.catSchemaPropertyCustomizer();
        ObjectMapper om = new ObjectMapper();

        assertThat(customizer.customize(null, new AnnotatedType(LocalDateTime.class))).isNull();

        Schema dtSchema = new Schema().type("string").format("date-time");
        customizer.customize(dtSchema, new AnnotatedType(om.constructType(LocalDateTime.class)));
        assertThat(dtSchema.getFormat()).isNull();
        assertThat(dtSchema.getPattern()).contains("\\d{4}-\\d{2}-\\d{2}");
        assertThat(dtSchema.getExample()).isEqualTo("2025-01-01 12:00:00");

        Schema dateSchema = new Schema().type("string");
        customizer.customize(dateSchema, new AnnotatedType(LocalDate.class));
        assertThat(dateSchema.getFormat()).isEqualTo("date");

        Schema timeSchema = new Schema().type("string").format("partial-time");
        customizer.customize(timeSchema, new AnnotatedType(LocalTime.class));
        assertThat(timeSchema.getFormat()).isNull();
        assertThat(timeSchema.getExample()).isEqualTo("12:00:00");

        // 包装 Long -> string
        Schema boxedLong = new Schema().type("integer").format("int64");
        customizer.customize(boxedLong, new AnnotatedType(Long.class));
        assertThat(boxedLong.getType()).isEqualTo("string");
        assertThat(boxedLong.getTypes()).containsExactly("string");
        assertThat(boxedLong.getFormat()).isNull();

        // 基本类型 long -> 保持 integer(int64)
        Schema primitiveLong = new Schema().type("integer").format("int64");
        customizer.customize(primitiveLong, new AnnotatedType(long.class));
        assertThat(primitiveLong.getType()).isEqualTo("integer");
        assertThat(primitiveLong.getFormat()).isEqualTo("int64");
    }

    @Test
    @DisplayName("docResourceConfigurer 应注册 doc.html、webjars 与 favicon.ico 静态资源映射")
    void docResourceConfigurerShouldRegisterKnife4jStaticHandlers() {
        ResourceHandlerRegistry registry = new ResourceHandlerRegistry(
                new StaticApplicationContext(), new MockServletContext());

        config.docResourceConfigurer().addResourceHandlers(registry);

        assertThat(registry.hasMappingForPattern("/doc.html")).isTrue();
        assertThat(registry.hasMappingForPattern("/webjars/**")).isTrue();
        assertThat(registry.hasMappingForPattern("/favicon.ico")).isTrue();
    }

}

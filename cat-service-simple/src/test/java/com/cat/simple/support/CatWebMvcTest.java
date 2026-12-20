package com.cat.simple.support;

import com.cat.common.security.config.SecurityAutoConfiguration;
import com.cat.common.web.config.WebAutoConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.core.annotation.AliasFor;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 统一 Web 切片测试元注解：
 * <ul>
 *   <li>激活隔离的 {@code test} profile（避免加载 {@code dev} 环境的外部库与 context-path 配置）</li>
 *   <li>自动加载 {@link WebAutoConfiguration}（全局异常、TraceId、Jackson 时间与 Long 序列化）与 {@link SecurityAutoConfiguration}（统一 401/403 JSON 响应与白名单）</li>
 *   <li>不启动 MyBatis / Redis / S3，Service 依赖统一通过 {@code @MockitoBean} 注入</li>
 * </ul>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@ActiveProfiles("test")
@WebMvcTest(properties = {
        "spring.cloud.discovery.enabled=false",
        "spring.cloud.nacos.discovery.enabled=false",
        "spring.cloud.nacos.config.enabled=false",
        "spring.cloud.nacos.config.import-check.enabled=false"
})
@ImportAutoConfiguration({WebAutoConfiguration.class, SecurityAutoConfiguration.class})
public @interface CatWebMvcTest {

    @AliasFor(annotation = WebMvcTest.class, attribute = "value")
    Class<?>[] value() default {};

    @AliasFor(annotation = WebMvcTest.class, attribute = "controllers")
    Class<?>[] controllers() default {};

}

package com.cat.simple.support;

import org.junit.jupiter.api.Tag;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.freemarker.FreeMarkerAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.mail.MailSenderAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ActiveProfiles;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * L2 缓存联调测试元注解（默认复用 dev Redis，可在 {@code application-test.yaml} 中按需覆写 Redis 配置；仅手工按需运行，不参与 {@code mvn test/package}）：
 * <ul>
 *   <li>仅加载 Redisson + {@code CacheAutoConfiguration} + Jackson，不启 Web / MySQL / S3 / Mail</li>
 *   <li>强制覆盖 {@code spring.application.name=joker-box-it}，所有测试 Key 落在 {@code joker-box-it:*} 下，100% 隔离业务缓存</li>
 * </ul>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Tag("integration")
@ActiveProfiles({"dev", "test"})
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = CatCacheIT.CacheSliceConfig.class,
        properties = {
                "spring.application.name=joker-box-it",
                "cat.s3.enabled=false"
        }
)
public @interface CatCacheIT {

    @Configuration(proxyBeanMethods = false)
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class,
            com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration.class,
            com.cat.common.mybatis.config.MybatisPlusAutoConfiguration.class,
            MailSenderAutoConfiguration.class,
            FreeMarkerAutoConfiguration.class
    })
    class CacheSliceConfig {
    }

}

package com.cat.simple.support;

import com.cat.simple.config.MybatisConfig;
import org.junit.jupiter.api.Tag;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceTransactionManagerAutoConfiguration;
import org.springframework.boot.autoconfigure.transaction.TransactionAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * L2 Mapper 联调测试元注解（默认复用 dev MySQL，可在 {@code application-test.yaml} 中按需覆写数据源；仅手工按需运行，不参与 {@code mvn test/package}）：
 * <ul>
 *   <li>仅加载 DataSource + MyBatis-Plus + {@link MybatisConfig}，不启 Web / Redis / S3 / Mail</li>
 *   <li>默认开启 {@link Transactional}，每个测试方法结束后由 Spring Test 自动回滚，不污染数据库</li>
 * </ul>
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Tag("integration")
@ActiveProfiles({"dev", "test"})
@Transactional
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        classes = CatMapperIT.MapperSliceConfig.class
)
public @interface CatMapperIT {

    @Configuration(proxyBeanMethods = false)
    @Import(MybatisConfig.class)
    @ImportAutoConfiguration({
            DataSourceAutoConfiguration.class,
            DataSourceTransactionManagerAutoConfiguration.class,
            TransactionAutoConfiguration.class,
            com.baomidou.mybatisplus.autoconfigure.MybatisPlusAutoConfiguration.class,
            com.cat.common.mybatis.config.MybatisPlusAutoConfiguration.class
    })
    class MapperSliceConfig {
    }

}

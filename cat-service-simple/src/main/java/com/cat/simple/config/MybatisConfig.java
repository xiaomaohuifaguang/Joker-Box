package com.cat.simple.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis Mapper 扫描配置：
 * 与 {@link com.cat.simple.CatSimpleApplication} 解耦，避免 {@code @WebMvcTest} 等切片测试误触发 Mapper 扫描。
 */
@Configuration(proxyBeanMethods = false)
@MapperScan("com.cat.simple.**.mapper")
public class MybatisConfig {

}

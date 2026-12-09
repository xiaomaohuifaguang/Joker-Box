package com.cat.simple;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Joker-Box 核心综合业务服务启动类（{@code @MapperScan} 等扫描配置已拆至独立配置类以支持切片测试）
 */
@SpringBootApplication(proxyBeanMethods = false)
public class CatSimpleApplication {

    public static void main(String[] args) {
        SpringApplication.run(CatSimpleApplication.class, args);
    }

}

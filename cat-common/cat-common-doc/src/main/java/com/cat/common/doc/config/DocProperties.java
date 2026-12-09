package com.cat.common.doc.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 接口文档配置属性
 */
@Data
@ConfigurationProperties(prefix = "cat.doc")
public class DocProperties {

    /**
     * 文档标题
     */
    private String title = "Joker-Box API";

    /**
     * 文档描述
     */
    private String description = "Joker-Box 接口文档";

    /**
     * 接口版本
     */
    private String version = "1.0.0";

    /**
     * 联系人名称
     */
    private String contactName = "小猫会发光";

    /**
     * 联系人链接
     */
    private String contactUrl = "";

    /**
     * 联系人邮箱
     */
    private String contactEmail = "xiaomaohuifaguang@163.com";

}

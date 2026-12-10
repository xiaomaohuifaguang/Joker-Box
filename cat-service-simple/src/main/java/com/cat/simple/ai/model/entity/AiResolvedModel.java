package com.cat.simple.ai.model.entity;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 服务端内部解析后的可执行模型配置（包含解密后的生效 BaseUrl 与 ApiKey，严禁序列化或暴露至对外接口）
 */
@Data
@Accessors(chain = true)
public class AiResolvedModel {

    private String id;
    private String name;
    private String model;
    private String type;
    private Integer dimension;
    private Boolean vision;
    private String baseUrl;
    private String apiKey;

}

package com.cat.simple.ai.model.entity;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 模型联合渠道/供应商查询内部投影（含密态 apiKey/channelApiKey，可安全写入 Redis 缓存，禁止直接返回 Controller）
 */
@Data
public class AiModelDetail implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    private String id;
    private String name;
    private String model;
    private Integer channelId;
    private String type;
    private Integer dimension;
    private String baseUrl;
    private Boolean vision;
    private String completionsPath;
    private String embeddingsPath;
    private String apiKey;
    private String description;
    private String userId;
    private LocalDateTime createTime;
    private String providerName;
    private String providerBaseUrl;
    private String channelName;
    private String channelBaseUrl;
    private String channelApiKey;

}

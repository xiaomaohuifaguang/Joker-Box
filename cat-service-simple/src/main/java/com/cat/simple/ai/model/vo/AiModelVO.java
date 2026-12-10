package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * AI 模型视图对象（严禁暴露原始或密文 API Key）
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 模型视图对象")
public class AiModelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "模型 ID")
    private String id;

    @Schema(description = "模型展示名称")
    private String name;

    @Schema(description = "底层模型标识")
    private String model;

    @Schema(description = "渠道 ID")
    private Integer channelId;

    @Schema(description = "模型类型（CHAT / EMBEDDING）")
    private String type;

    @Schema(description = "向量维度")
    private Integer dimension;

    @Schema(description = "模型级 Base URL")
    private String baseUrl;

    @Schema(description = "是否支持图像理解")
    private Boolean vision;

    @Schema(description = "completions 请求路径")
    private String completionsPath;

    @Schema(description = "embeddings 请求路径")
    private String embeddingsPath;

    @Schema(description = "模型级 API Key 脱敏展示值")
    private String apiKeyMasked;

    @Schema(description = "是否已配置模型级 API Key")
    private Boolean hasApiKey;

    @Schema(description = "模型描述")
    private String description;

    @Schema(description = "创建人用户 ID")
    private String userId;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "供应商名称")
    private String providerName;

    @Schema(description = "供应商 Base URL")
    private String providerBaseUrl;

    @Schema(description = "渠道名称")
    private String channelName;

    @Schema(description = "渠道 Base URL")
    private String channelBaseUrl;

}

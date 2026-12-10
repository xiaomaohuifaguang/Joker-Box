package com.cat.simple.ai.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * AI 模型渠道视图对象（仅展示脱敏后的 API Key 掩码，严禁暴露真实密钥）
 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "AI 模型渠道视图对象")
public class AiChannelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "渠道 ID")
    private Integer id;

    @Schema(description = "渠道名称")
    private String name;

    @Schema(description = "供应商 ID")
    private Integer providerId;

    @Schema(description = "自定义 Base URL")
    private String baseUrl;

    @Schema(description = "API Key 脱敏展示值")
    private String apiKeyMasked;

    @Schema(description = "是否已配置 API Key")
    private Boolean hasApiKey;

    @Schema(description = "是否自定义渠道")
    private Boolean isCustom;

    @Schema(description = "供应商名称")
    private String providerName;

    @Schema(description = "供应商 Base URL")
    private String providerBaseUrl;

    @Schema(description = "渠道下模型列表")
    private List<AiModelVO> models;

}

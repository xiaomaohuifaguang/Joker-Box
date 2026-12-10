package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 渠道连通性测试与远端模型拉取请求参数
 */
@Data
@Schema(description = "渠道连通性测试/拉取模型请求参数")
public class AiChannelProbeDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "已保存渠道 ID（可选；提供且未传 apiKey 时自动复用已加密密钥）")
    private Integer channelId;

    @Schema(description = "供应商 ID（可选；优先使用对应供应商 Base URL）")
    private Integer providerId;

    @Schema(description = "自定义 Base URL（未指定 providerId 时使用）")
    private String baseUrl;

    @Schema(description = "API Key（测试未保存配置或覆盖测试时传入）")
    private String apiKey;

}

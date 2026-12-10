package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 新增 AI 模型请求参数
 */
@Data
@Schema(description = "新增 AI 模型请求参数")
public class AiModelCreateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "模型名称不能为空")
    @Schema(description = "模型展示名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank(message = "模型标识不能为空")
    @Schema(description = "底层模型标识（例如 gpt-4o、bge-m3）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String model;

    @Schema(description = "所属渠道 ID（为空表示自定义独立模型）")
    private Integer channelId;

    @NotBlank(message = "模型类型不能为空")
    @Schema(description = "模型类型（CHAT / EMBEDDING）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String type;

    @Schema(description = "向量维度（EMBEDDING 模型使用）")
    private Integer dimension;

    @Schema(description = "模型级覆盖 Base URL")
    private String baseUrl;

    @Schema(description = "是否支持图像理解")
    private Boolean vision;

    @Schema(description = "自定义 completions 请求路径")
    private String completionsPath;

    @Schema(description = "自定义 embeddings 请求路径")
    private String embeddingsPath;

    @Schema(description = "模型级 API Key（明文提交，入库前自动加密）")
    private String apiKey;

    @Schema(description = "模型描述")
    private String description;

}

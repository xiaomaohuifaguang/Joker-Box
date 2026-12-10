package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 修改 AI 渠道请求参数
 */
@Data
@Schema(description = "修改 AI 渠道请求参数")
public class AiChannelUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "渠道 ID 不能为空")
    @Schema(description = "渠道 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "渠道名称不能为空")
    @Schema(description = "渠道名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "关联供应商 ID（为空表示自定义渠道）")
    private Integer providerId;

    @Schema(description = "自定义 Base URL")
    private String baseUrl;

    @Schema(description = "新的 API Key（留空表示保留原密钥不变）")
    private String apiKey;

    @Schema(description = "渠道下全量同步的模型列表（为 null 时不同步模型列表）")
    private List<AiChannelModelItemDTO> models;

}

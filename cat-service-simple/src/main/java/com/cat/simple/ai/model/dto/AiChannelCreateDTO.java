package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 新增 AI 渠道请求参数
 */
@Data
@Schema(description = "新增 AI 渠道请求参数")
public class AiChannelCreateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "渠道名称不能为空")
    @Schema(description = "渠道名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Schema(description = "关联供应商 ID（为空表示自定义渠道）")
    private Integer providerId;

    @Schema(description = "自定义 Base URL")
    private String baseUrl;

    @Schema(description = "渠道 API Key（明文提交，入库前自动加密）")
    private String apiKey;

    @Schema(description = "渠道下同步创建的模型列表")
    private List<AiChannelModelItemDTO> models;

}

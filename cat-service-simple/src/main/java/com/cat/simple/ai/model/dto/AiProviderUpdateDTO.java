package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 修改 AI 供应商请求参数
 */
@Data
@Schema(description = "修改 AI 供应商请求参数")
public class AiProviderUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "供应商 ID 不能为空")
    @Schema(description = "供应商 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "供应商名称不能为空")
    @Size(max = 128, message = "供应商名称长度不能超过128")
    @Schema(description = "供应商名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @NotBlank(message = "供应商 BaseUrl 不能为空")
    @Schema(description = "供应商默认 Base URL", requiredMode = Schema.RequiredMode.REQUIRED)
    private String baseUrl;

}

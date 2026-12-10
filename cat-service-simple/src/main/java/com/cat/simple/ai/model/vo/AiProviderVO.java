package com.cat.simple.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * AI 供应商视图对象
 */
@Data
@Schema(description = "AI 供应商视图对象")
public class AiProviderVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "供应商 ID")
    private Integer id;

    @Schema(description = "供应商名称")
    private String name;

    @Schema(description = "供应商默认 Base URL")
    private String baseUrl;

}

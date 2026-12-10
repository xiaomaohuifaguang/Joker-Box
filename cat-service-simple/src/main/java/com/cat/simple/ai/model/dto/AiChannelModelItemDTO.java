package com.cat.simple.ai.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 渠道下同步维护的模型项参数
 */
@Data
@Schema(description = "渠道关联模型项")
public class AiChannelModelItemDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "底层模型标识（例如 gpt-4o）")
    private String model;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "是否支持图像理解")
    private Boolean vision;

}

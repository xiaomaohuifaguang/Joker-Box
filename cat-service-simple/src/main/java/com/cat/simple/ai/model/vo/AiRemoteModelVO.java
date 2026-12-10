package com.cat.simple.ai.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 从远端 AI 渠道拉取的模型条目视图对象
 */
@Data
@Accessors(chain = true)
@Schema(description = "远端渠道模型条目")
public class AiRemoteModelVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "底层模型标识")
    private String model;

    @Schema(description = "展示名称")
    private String name;

    @Schema(description = "是否支持图像理解")
    private Boolean vision;

}

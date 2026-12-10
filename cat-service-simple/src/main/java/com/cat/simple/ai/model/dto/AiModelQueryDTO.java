package com.cat.simple.ai.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * AI 模型分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "AI 模型分页查询参数")
public class AiModelQueryDTO extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "模型类型（CHAT / EMBEDDING）")
    private String type;

}

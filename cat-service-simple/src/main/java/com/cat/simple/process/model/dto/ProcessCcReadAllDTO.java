package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 按分类一键全部标记抄送已读入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "按分类全部标记抄送已读入参")
public class ProcessCcReadAllDTO {

    @NotBlank(message = "流程分类不能为空")
    @Schema(description = "流程分类编码（default / oa，必填）", requiredMode = Schema.RequiredMode.REQUIRED, example = "oa")
    private String processCategory;

}

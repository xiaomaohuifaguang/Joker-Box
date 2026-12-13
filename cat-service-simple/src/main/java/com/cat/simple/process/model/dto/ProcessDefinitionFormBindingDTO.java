package com.cat.simple.process.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 流程定义全局表单绑定入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "流程定义全局表单绑定入参")
public class ProcessDefinitionFormBindingDTO {

    @Schema(description = "动态表单 ID")
    private String formId;

    @Schema(description = "绑定的动态表单版本号（必须为已发布版本，不可为 DRAFT）")
    private String formVersion;

}

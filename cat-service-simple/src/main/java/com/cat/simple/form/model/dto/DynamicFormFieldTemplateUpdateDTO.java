package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 修改字段模板请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改字段模板请求参数")
public class DynamicFormFieldTemplateUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "字段模板 ID 不能为空")
    @Schema(description = "字段模板 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "模板标题不能为空")
    @Size(max = 64, message = "模板标题不能超过64字符")
    @Schema(description = "模板标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 500, message = "模板描述不能超过500字符")
    @Schema(description = "模板描述")
    private String description;

    @NotBlank(message = "字段模板 JSON 不能为空")
    @Schema(description = "字段模板 JSON 配置", requiredMode = Schema.RequiredMode.REQUIRED)
    private String fieldTemplate;

}

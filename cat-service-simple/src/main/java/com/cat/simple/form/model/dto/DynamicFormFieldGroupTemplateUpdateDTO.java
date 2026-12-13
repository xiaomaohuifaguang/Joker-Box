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
 * 修改字段分组模板请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改字段分组模板请求参数")
public class DynamicFormFieldGroupTemplateUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotNull(message = "字段分组模板 ID 不能为空")
    @Schema(description = "字段分组模板 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer id;

    @NotBlank(message = "分组模板标题不能为空")
    @Size(max = 64, message = "分组模板标题不能超过64字符")
    @Schema(description = "分组模板标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Size(max = 500, message = "分组模板描述不能超过500字符")
    @Schema(description = "分组模板描述")
    private String description;

    @NotBlank(message = "字段模板集 JSON 不能为空")
    @Schema(description = "字段模板集 JSON 配置", requiredMode = Schema.RequiredMode.REQUIRED)
    private String fieldsTemplate;

    @Schema(description = "联动规则 JSON 配置")
    private String linkageRules;

}

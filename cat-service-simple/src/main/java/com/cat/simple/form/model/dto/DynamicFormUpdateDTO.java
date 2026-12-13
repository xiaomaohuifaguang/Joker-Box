package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 修改动态表单草稿请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改动态表单草稿请求参数")
public class DynamicFormUpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "表单 ID 不能为空")
    @Schema(description = "表单 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private String id;

    @NotBlank(message = "表单名称不能为空")
    @Size(max = 64, message = "表单名称长度不能超过64字符")
    @Schema(description = "表单名称", requiredMode = Schema.RequiredMode.REQUIRED)
    private String name;

    @Size(max = 500, message = "表单描述长度不能超过500字符")
    @Schema(description = "表单描述")
    private String description;

    @Schema(description = "未分组字段列表")
    private List<DynamicFormFieldDTO> fields;

    @Schema(description = "字段分组列表")
    private List<DynamicFormFieldGroupDTO> groups;

    @Schema(description = "字段联动规则列表")
    private List<DynamicFormLinkageRuleDTO> linkageRules;

}

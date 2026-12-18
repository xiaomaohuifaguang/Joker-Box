package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * 自定义组件字段通用后端动作请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "自定义组件字段通用动作入参")
public class CustomFieldActionDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "自定义字段类型 customType 不能为空")
    @Schema(description = "自定义字段二级类型编码", requiredMode = Schema.RequiredMode.REQUIRED)
    private String customType;

    @NotBlank(message = "动作标识 action 不能为空")
    @Schema(description = "动作标识", requiredMode = Schema.RequiredMode.REQUIRED)
    private String action;

    @Schema(description = "动作业务参数")
    private Map<String, Object> params;

    @Schema(description = "所属动态表单 ID（可选）")
    private String formId;

    @Schema(description = "所属字段 fieldId（可选）")
    private String fieldId;

    @Schema(description = "当前表单值上下文快照（可选）")
    private Map<String, Object> formData;

}

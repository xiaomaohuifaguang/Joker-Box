package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.Map;

/**
 * 动态表单实例数据提交请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "动态表单数据提交参数")
public class FormDataSubmitDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "表单 ID（对外提交接口必填；编辑已有实例时需与 formInstanceId 一并传入）",
            requiredMode = Schema.RequiredMode.REQUIRED)
    private String formId;

    @Schema(description = "表单版本号（留空时取表单最新已发布版本）")
    private String version;

    @Schema(description = "表单实例 ID（编辑已有实例时传入）")
    private String formInstanceId;

    @Schema(description = "表单填报数据（fieldId -> 值）")
    private Map<String, Object> data;

}

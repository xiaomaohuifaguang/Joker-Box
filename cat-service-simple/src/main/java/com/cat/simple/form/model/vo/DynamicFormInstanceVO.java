package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 动态表单实例视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单实例视图对象")
public class DynamicFormInstanceVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "表单实例 ID")
    private String id;

    @Schema(description = "关联表单 ID")
    private String formId;

    @Schema(description = "关联表单名称")
    private String formName;

    @Schema(description = "填报时的表单版本号")
    private String version;

    @Schema(description = "提交人 ID")
    private String createBy;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    @Schema(description = "填报数据快照")
    private Map<String, Object> formData;

}

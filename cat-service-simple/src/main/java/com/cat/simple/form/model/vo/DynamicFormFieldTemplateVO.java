package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 字段模板视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "字段模板视图对象")
public class DynamicFormFieldTemplateVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "字段模板 ID")
    private Integer id;

    @Schema(description = "模板标题")
    private String title;

    @Schema(description = "模板描述")
    private String description;

    @Schema(description = "字段模板 JSON 配置")
    private String fieldTemplate;

}

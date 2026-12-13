package com.cat.simple.form.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段分组入参
 */
@Data
@Accessors(chain = true)
@Schema(description = "动态表单字段分组入参")
public class DynamicFormFieldGroupDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "分组名称")
    private String name;

    @Schema(description = "分组描述")
    private String description;

    @Schema(description = "分组排序（越小越靠前）")
    private Integer sort;

    @Schema(description = "默认折叠（0 展开 / 1 折叠）")
    private String collapsed;

    @Schema(description = "分组内字段列表")
    private List<DynamicFormFieldDTO> fields;

}

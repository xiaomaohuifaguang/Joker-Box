package com.cat.simple.form.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单字段分组视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "动态表单字段分组视图对象")
public class DynamicFormFieldGroupVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "分组 ID")
    private String id;

    @Schema(description = "分组名称")
    private String name;

    @Schema(description = "分组描述")
    private String description;

    @Schema(description = "分组排序（越小越靠前）")
    private Integer sort;

    @Schema(description = "默认折叠（0 展开 / 1 折叠）")
    private String collapsed;

    @Schema(description = "分组内字段列表")
    private List<DynamicFormFieldVO> fields;

}

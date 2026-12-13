package com.cat.simple.form.model.dto;

import com.cat.common.model.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serial;

/**
 * 字段分组模板分页查询参数
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Accessors(chain = true)
@Schema(description = "字段分组模板分页查询参数")
public class DynamicFormFieldGroupTemplateQueryDTO extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

}

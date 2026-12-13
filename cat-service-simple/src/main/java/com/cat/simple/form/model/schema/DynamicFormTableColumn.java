package com.cat.simple.form.model.schema;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 动态表格字段列定义（仅 {@code TABLE} 类型使用）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "动态表格列定义")
public class DynamicFormTableColumn implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "列标识")
    private String key;

    @Schema(description = "列标题")
    private String title;

}

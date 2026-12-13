package com.cat.simple.form.model.schema;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 动态表单静态候选项值对象（支持级联嵌套）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "动态表单候选项配置")
public class DynamicFormOption implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "选项显示文本")
    private String label;

    @Schema(description = "选项值")
    private String value;

    @Schema(description = "是否可见（默认 true）")
    private Boolean visible = true;

    @Schema(description = "子级选项（级联场景使用）")
    private List<DynamicFormOption> children;

}

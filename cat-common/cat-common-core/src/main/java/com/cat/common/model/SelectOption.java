package com.cat.common.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 通用下拉选择器选项
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@Schema(description = "通用下拉选择器选项")
public class SelectOption implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "选项值（ID/编码）")
    private Object key;

    @Schema(description = "选项显示文本")
    private String value;

}

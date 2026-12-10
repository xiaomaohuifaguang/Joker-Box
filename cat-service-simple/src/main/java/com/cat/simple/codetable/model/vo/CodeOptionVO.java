package com.cat.simple.codetable.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 码表选项视图对象（支持平铺与树形级联展示）
 */
@Data
@Accessors(chain = true)
@Schema(description = "码表选项视图对象")
public class CodeOptionVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "标签")
    private String label;

    @Schema(description = "值")
    private String value;

    @Schema(description = "子级选项")
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    private List<CodeOptionVO> children;

}

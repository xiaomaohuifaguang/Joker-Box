package com.cat.common.model;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 通用级联选择节点
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Accessors(chain = true)
@Schema(description = "通用级联选择节点")
public class Cascade implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点值")
    private String value;

    @Schema(description = "节点显示文本")
    private String label;

    @Schema(description = "子节点列表")
    private List<Cascade> children;

}

package com.cat.simple.rapiddev.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 代码生成目录树节点视图对象（支持目录与文件两类节点，前端可直接对接树形目录组件）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "代码生成目录树节点视图对象")
public class GeneratedTreeNodeVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "节点展示名称（纯中间单子目录已自动折叠，如 java/com/cat/simple/website）")
    private String name;

    @Schema(description = "相对于仓库根的完整真实路径（可作为前端树节点唯一 key）")
    private String path;

    @Schema(description = "节点类型（dir / file）")
    private String type;

    @Schema(description = "代码语言标识（仅 file 节点有值：java / xml / markdown / ts / tsx）")
    private String language;

    @Schema(description = "渲染后的完整文件内容（仅 file 节点有值）")
    private String content;

    @Schema(description = "子节点列表（仅 dir 节点有值；同级目录在前、文件在后按名称排序）")
    private List<GeneratedTreeNodeVO> children;

}

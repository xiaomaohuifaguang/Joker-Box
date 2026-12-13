package com.cat.simple.rapiddev.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.List;

/**
 * 代码生成预览总览视图对象
 */
@Data
@Accessors(chain = true)
@Schema(description = "代码生成预览总览视图对象")
public class CodeGenPreviewVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "源数据库表名")
    private String tableName;

    @Schema(description = "表注释")
    private String tableComment;

    @Schema(description = "目标业务域包名")
    private String domainPackage;

    @Schema(description = "生成的实体大驼峰前缀（如 Website）")
    private String entityName;

    @Schema(description = "生成清单与接入说明（Markdown 格式）")
    private String readme;

    @Schema(description = "生成文件总数")
    private int fileCount;

    @Schema(description = "后端代码目录树（含业务分层、域 README 与可选单测，已自动折叠纯中间空目录）")
    private List<GeneratedTreeNodeVO> backendTree;

    @Schema(description = "前端代码目录树（含 types / api / hooks / FormDialog / page，关闭 includeFrontend 时为空数组）")
    private List<GeneratedTreeNodeVO> frontendTree;

}

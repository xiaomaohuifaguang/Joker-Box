package com.cat.simple.rapiddev.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 代码生成请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "代码生成请求参数")
public class CodeGenRequestDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @NotBlank(message = "表名不能为空")
    @Pattern(regexp = "^[A-Za-z0-9_]+$", message = "表名仅允许字母、数字与下划线")
    @Schema(description = "数据库表名（如 cat_website）", requiredMode = Schema.RequiredMode.REQUIRED)
    private String tableName;

    @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "服务模块名格式非法")
    @Schema(description = "目标服务模块目录名（默认 cat-service-simple）", example = "cat-service-simple")
    private String serviceModule = "cat-service-simple";

    @Pattern(regexp = "^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)*$", message = "基础包名格式非法")
    @Schema(description = "目标服务根包名（默认 com.cat.simple）", example = "com.cat.simple")
    private String basePackage = "com.cat.simple";

    @Pattern(regexp = "^[a-z][a-z0-9_]*$", message = "业务域包名仅允许小写字母、数字与下划线")
    @Schema(description = "业务域子包名（留空时自动取表名去 cat_ 前缀转小写）")
    private String domainName;

    @Schema(description = "是否一并生成后端 Service 与 WebMvc 单元测试骨架（默认 true）")
    private boolean includeTests = true;

    @Schema(description = "是否包含前端模板（Next.js + React 19 + shadcn/ui 标准 5 文件，默认 true）")
    private boolean includeFrontend = true;

}

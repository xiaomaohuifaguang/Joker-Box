package com.cat.simple.system.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 新增组织机构入参
 */
@Data
@Schema(description = "新增组织机构入参")
public class OrgCreateDTO {

    @Schema(description = "父级机构 ID（不传默认为根节点 -1）", example = "-1")
    private Integer parentId;

    @Schema(description = "机构名称", requiredMode = Schema.RequiredMode.REQUIRED, example = "研发部")
    @NotBlank(message = "机构名称不能为空")
    @Size(max = 100, message = "机构名称长度不能超过100")
    private String name;

}

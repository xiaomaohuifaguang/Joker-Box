package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;

/**
 * 组织机构选择器回显视图对象（含完整机构路径与删除兜底标记）
 */
@Data
@Accessors(chain = true)
@Schema(description = "组织机构选择器回显视图对象")
public class OrgDisplayVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "组织 ID")
    private Integer id;

    @Schema(description = "机构名称")
    private String name;

    @Schema(description = "父级机构 ID")
    private Integer parentId;

    @Schema(description = "机构完整路径（以 / 分隔）")
    private String fullPath;

    @Schema(description = "是否已删除（兜底回显标记）")
    private Boolean deleted;

}

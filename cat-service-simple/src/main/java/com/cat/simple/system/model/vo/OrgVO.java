package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 组织机构视图对象
 */
@Data
@Schema(description = "组织机构视图对象")
public class OrgVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "组织 ID")
    private Integer id;

    @Schema(description = "父级机构 ID")
    private Integer parentId;

    @Schema(description = "父级机构名称")
    private String parentName;

    @Schema(description = "机构名称")
    private String name;

    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

}

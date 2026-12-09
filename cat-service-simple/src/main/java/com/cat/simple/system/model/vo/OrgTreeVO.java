package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 组织机构树节点视图对象
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "组织机构树节点")
public class OrgTreeVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "组织 ID")
    private Integer id;

    @Schema(description = "机构名称")
    private String name;

    @Schema(description = "父级机构 ID")
    private Integer parentId;

    @Schema(description = "父级机构名称")
    private String parentName;

    @Schema(description = "子机构列表")
    private List<OrgTreeVO> children = new ArrayList<>();

}

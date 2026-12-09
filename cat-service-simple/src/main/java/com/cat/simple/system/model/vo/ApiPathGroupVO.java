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
 * API 路径分组节点（服务 -> 分组 -> 接口列表）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "API路径分组节点")
public class ApiPathGroupVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "分组名称")
    private String groupName;

    @Schema(description = "分组下的接口列表")
    private List<ApiPathBindVO> apiPaths = new ArrayList<>();

}

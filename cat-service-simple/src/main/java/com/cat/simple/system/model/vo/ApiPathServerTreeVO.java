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
 * API 路径服务树节点（供菜单与角色绑定 API 使用）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Accessors(chain = true)
@Schema(description = "API路径服务树节点")
public class ApiPathServerTreeVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "服务名称")
    private String server;

    @Schema(description = "分组列表")
    private List<ApiPathGroupVO> groups = new ArrayList<>();

}

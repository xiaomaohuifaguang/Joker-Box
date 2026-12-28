package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.ArrayList;
import java.util.List;

/**
 * 权限资源管理树节点视图对象（完整四类节点，共 18 字段）
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "权限资源管理树节点")
public class PermissionTreeVO extends PermissionVO {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "有效启用状态（自身及全部祖先均为启用时为 true）")
    private boolean effectiveEnabled;

    @Schema(description = "子节点列表")
    private List<PermissionTreeVO> children = new ArrayList<>();

}

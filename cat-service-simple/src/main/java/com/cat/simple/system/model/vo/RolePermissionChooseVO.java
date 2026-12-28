package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * 角色已选权限节点回显视图对象（实质节点独立勾选 + DIR 三态分组）
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "角色已选权限节点回显")
public class RolePermissionChooseVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "已选中的实质节点（MENU/ROUTE/ACTION）及全选 DIR 节点 ID 列表")
    private List<Integer> checkedIds = new ArrayList<>();

    @Schema(description = "部分子孙被选中的半选 DIR 节点 ID 列表")
    private List<Integer> halfCheckedIds = new ArrayList<>();

}

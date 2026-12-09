package com.cat.simple.system.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.util.ArrayList;
import java.util.List;

/**
 * 菜单树节点视图对象
 */
@Data
@EqualsAndHashCode(callSuper = true)
@Schema(description = "菜单树节点")
public class MenuTreeVO extends MenuVO {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "子菜单列表")
    private List<MenuTreeVO> children = new ArrayList<>();

}

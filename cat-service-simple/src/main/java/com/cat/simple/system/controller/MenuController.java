package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.system.model.dto.MenuCreateDTO;
import com.cat.simple.system.model.dto.MenuQueryDTO;
import com.cat.simple.system.model.dto.MenuSaveDTO;
import com.cat.simple.system.model.dto.MenuUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.MenuTreeVO;
import com.cat.simple.system.model.vo.MenuVO;
import com.cat.simple.system.service.MenuService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 菜单管理接口
 */
@Tag(name = "菜单管理")
@Validated
@RestController
@RequestMapping("/menu")
@RequiredArgsConstructor
public class MenuController {

    private final MenuService menuService;

    @Operation(summary = "新增菜单")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody MenuCreateDTO dto) {
        return HttpResult.back(menuService.add(dto));
    }

    @Operation(summary = "删除菜单")
    @PostMapping("/remove")
    public HttpResult<Void> remove(@Parameter(description = "菜单 ID", required = true) @RequestParam Integer id) {
        menuService.remove(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改菜单")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody MenuUpdateDTO dto) {
        menuService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "保存菜单及关联API")
    @PostMapping("/save")
    public HttpResult<Void> save(@Valid @RequestBody MenuSaveDTO dto) {
        menuService.save(dto);
        return HttpResult.back();
    }

    @Operation(summary = "菜单详情")
    @GetMapping("/info")
    public HttpResult<MenuVO> info(@Parameter(description = "菜单 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(menuService.info(id));
    }

    @Operation(summary = "分页查询菜单")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<MenuVO>> queryPage(@RequestBody(required = false) MenuQueryDTO query) {
        return HttpResult.back(menuService.queryPage(query));
    }

    @Operation(summary = "当前用户有权限的菜单树")
    @GetMapping("/menuTree")
    public HttpResult<List<MenuTreeVO>> menuTree(
            @Parameter(description = "菜单类型（-1 后台，-2 前台）")
            @RequestParam(defaultValue = "-2") Integer menuType) {
        return HttpResult.back(menuService.queryAllByAuth(menuType));
    }

    @Operation(summary = "全部菜单树")
    @GetMapping("/menuTreeAll")
    public HttpResult<List<MenuTreeVO>> menuTreeAll(
            @Parameter(description = "菜单类型（-1 后台，-2 前台）")
            @RequestParam(defaultValue = "-1") Integer menuType) {
        return HttpResult.back(menuService.queryAll(menuType));
    }

    @Operation(summary = "角色已选菜单 ID 集合")
    @GetMapping("/menuChoose")
    public HttpResult<List<Integer>> queryMenuChoose(
            @Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId,
            @Parameter(description = "菜单类型（-1 后台，-2 前台）") @RequestParam(defaultValue = "-1") Integer menuType) {
        return HttpResult.back(menuService.queryMenuChoose(roleId, menuType));
    }

    @Operation(summary = "菜单关联API路径关系树")
    @GetMapping("/apiPathTreeWithMenu")
    public HttpResult<List<ApiPathServerTreeVO>> apiPathTreeWithMenu(
            @Parameter(description = "菜单 ID", required = true) @RequestParam Integer menuId) {
        return HttpResult.back(menuService.apiPathTree(menuId));
    }

}

package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.system.model.dto.PermissionBatchSortDTO;
import com.cat.simple.system.model.dto.PermissionCreateDTO;
import com.cat.simple.system.model.dto.PermissionQueryDTO;
import com.cat.simple.system.model.dto.PermissionSaveDTO;
import com.cat.simple.system.model.dto.PermissionUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.PermissionTreeVO;
import com.cat.simple.system.model.vo.PermissionVO;
import com.cat.simple.system.model.vo.RolePermissionChooseVO;
import com.cat.simple.system.model.vo.UserAccessVO;
import com.cat.simple.system.service.PermissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
 * 统一权限资源管理接口
 */
@Tag(name = "权限管理")
@Validated
@RestController
@RequestMapping("/permission")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionService permissionService;

    @Operation(summary = "当前用户按端访问权限快照")
    @GetMapping("/myAccess")
    public HttpResult<UserAccessVO> myAccess(
            @Parameter(description = "所属端（ADMIN 后台，FRONT 前台）")
            @RequestParam(defaultValue = "FRONT") String scope) {
        return HttpResult.back(permissionService.myAccess(scope));
    }

    @Operation(summary = "权限资源管理树（完整四类节点）")
    @GetMapping("/tree")
    public HttpResult<List<PermissionTreeVO>> tree(
            @Parameter(description = "所属端（ADMIN 后台，FRONT 前台）")
            @RequestParam(defaultValue = "ADMIN") String scope,
            @Parameter(description = "是否包含已停用及祖先停用节点")
            @RequestParam(defaultValue = "true") Boolean includeDisabled) {
        return HttpResult.back(permissionService.tree(scope, includeDisabled));
    }

    @Operation(summary = "权限节点详情")
    @GetMapping("/info")
    public HttpResult<PermissionVO> info(
            @Parameter(description = "权限节点 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(permissionService.info(id));
    }

    @Operation(summary = "分页查询权限节点")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<PermissionVO>> queryPage(@RequestBody(required = false) PermissionQueryDTO query) {
        return HttpResult.back(permissionService.queryPage(query));
    }

    @Operation(summary = "新增权限节点")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody PermissionCreateDTO dto) {
        return HttpResult.back(permissionService.add(dto));
    }

    @Operation(summary = "修改权限节点")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody PermissionUpdateDTO dto) {
        permissionService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "保存权限节点及关联API")
    @PostMapping("/save")
    public HttpResult<Void> save(@Valid @RequestBody PermissionSaveDTO dto) {
        permissionService.save(dto);
        return HttpResult.back();
    }

    @Operation(summary = "批量拖拽排序/改挂")
    @PostMapping("/batchSort")
    public HttpResult<Void> batchSort(@Valid @RequestBody PermissionBatchSortDTO dto) {
        permissionService.batchSort(dto);
        return HttpResult.back();
    }

    @Operation(summary = "切换权限节点启用/停用状态")
    @PostMapping("/toggleStatus")
    public HttpResult<Void> toggleStatus(
            @Parameter(description = "权限节点 ID", required = true) @NotNull @RequestParam Integer id,
            @Parameter(description = "目标状态（1-启用，0-停用）", required = true) @NotBlank @RequestParam String status) {
        permissionService.toggleStatus(id, status);
        return HttpResult.back();
    }

    @Operation(summary = "删除权限节点")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "权限节点 ID", required = true) @NotNull @RequestParam Integer id,
            @Parameter(description = "仅含操作子节点时是否级联删除操作") @RequestParam(defaultValue = "false") boolean cascadeActions) {
        permissionService.remove(id, cascadeActions);
        return HttpResult.back();
    }

    @Operation(summary = "权限节点关联API路径关系树")
    @GetMapping("/apiPathTree")
    public HttpResult<List<ApiPathServerTreeVO>> apiPathTree(
            @Parameter(description = "权限节点 ID", required = true) @RequestParam Integer permissionId) {
        return HttpResult.back(permissionService.apiPathTree(permissionId));
    }

    @Operation(summary = "角色已选权限节点集合")
    @GetMapping("/roleChoose")
    public HttpResult<RolePermissionChooseVO> roleChoose(
            @Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId,
            @Parameter(description = "所属端（ADMIN 后台，FRONT 前台）") @RequestParam(defaultValue = "ADMIN") String scope) {
        return HttpResult.back(permissionService.roleChoose(roleId, scope));
    }

}

package com.cat.simple.system.controller;

import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.common.model.response.HttpResultStatus;
import com.cat.simple.system.model.dto.RoleQueryDTO;
import com.cat.simple.system.model.dto.RoleSaveDTO;
import com.cat.simple.system.model.vo.ApiPathServerTreeVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.service.RoleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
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
 * 角色管理接口
 */
@Tag(name = "角色管理")
@Validated
@RestController
@RequestMapping("/role")
@RequiredArgsConstructor
public class RoleController {

    private final RoleService roleService;

    @Operation(summary = "分页查询角色")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<RoleVO>> queryPage(@RequestBody(required = false) RoleQueryDTO query) {
        return HttpResult.back(roleService.queryPage(query));
    }

    @Operation(summary = "删除角色")
    @PostMapping("/delete")
    public HttpResult<Void> delete(@Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        roleService.delete(roleId);
        return HttpResult.back();
    }

    @Operation(summary = "强制删除角色（同时解除所有用户/API/菜单关联）")
    @PostMapping("/destroy")
    public HttpResult<Void> destroy(@Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        roleService.destroy(roleId);
        return HttpResult.back();
    }

    @Operation(summary = "新增角色")
    @PostMapping("/add")
    public HttpResult<RoleVO> add(
            @Parameter(description = "角色名称", required = true) @NotBlank(message = "角色名称不能为空") @RequestParam String roleName,
            @Parameter(description = "复制来源角色 ID（可选）") @RequestParam(required = false) Integer withRole) {
        return HttpResult.back(roleService.add(roleName, withRole));
    }

    @Operation(summary = "API路径关系树")
    @GetMapping("/apiPathTree")
    public HttpResult<List<ApiPathServerTreeVO>> apiPathTree() {
        return HttpResult.back(roleService.apiPathTree(null));
    }

    @Operation(summary = "角色关联API路径关系树")
    @GetMapping("/apiPathTreeWithRole")
    public HttpResult<List<ApiPathServerTreeVO>> apiPathTreeWithRole(
            @Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        return HttpResult.back(roleService.apiPathTree(roleId));
    }

    @Operation(summary = "角色详情")
    @GetMapping("/info")
    public HttpResult<RoleVO> info(@Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        return HttpResult.back(roleService.info(roleId));
    }

    @Operation(summary = "保存角色及权限配置")
    @PostMapping("/save")
    public HttpResult<Void> save(@Valid @RequestBody RoleSaveDTO dto) {
        roleService.save(dto);
        return HttpResult.back();
    }

    @Operation(summary = "校验角色与接口路径是否匹配")
    @PostMapping("/allow")
    public HttpResult<Void> allow(
            @RequestBody(required = false) List<Integer> userRoleIds,
            @Parameter(description = "服务名（spring.application.name）", required = true) @NotBlank(message = "服务名不能为空") @RequestParam String server,
            @Parameter(description = "API 路径", required = true) @NotBlank(message = "API路径不能为空") @RequestParam String path) {
        boolean allowed = roleService.allow(userRoleIds, server, path);
        return allowed
                ? HttpResult.back()
                : HttpResult.back(HttpResultStatus.ERROR, null, "角色不在范围内");
    }

    @Operation(summary = "角色下拉选择器")
    @GetMapping("/selector")
    public HttpResult<List<SelectOption>> selector() {
        return HttpResult.back(roleService.selector());
    }

}

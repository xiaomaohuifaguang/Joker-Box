package com.cat.simple.system.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.system.model.dto.UserQueryDTO;
import com.cat.simple.system.model.dto.UserScopeSelectorDTO;
import com.cat.simple.system.model.vo.OrgVO;
import com.cat.simple.system.model.vo.RoleVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.model.vo.UserVO;
import com.cat.simple.system.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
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
 * 用户管理接口
 */
@Tag(name = "用户管理")
@Validated
@RestController
@RequestMapping("/user")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    @Operation(summary = "分页查询用户")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<UserVO>> queryPage(@RequestBody(required = false) UserQueryDTO query) {
        return HttpResult.back(userService.queryPage(query));
    }

    @Operation(summary = "删除用户")
    @PostMapping("/delete")
    public HttpResult<Void> delete(@Parameter(description = "用户 ID", required = true) @RequestParam Integer userId) {
        userService.delete(userId);
        return HttpResult.back();
    }

    @Operation(summary = "用户详情")
    @GetMapping("/userInfo")
    public HttpResult<UserVO> userInfo(@Parameter(description = "用户 ID", required = true) @RequestParam Integer userId) {
        return HttpResult.back(userService.getUserInfo(userId));
    }

    @Operation(summary = "用户已绑定角色")
    @GetMapping("/roles")
    public HttpResult<List<RoleVO>> roles(@Parameter(description = "用户 ID", required = true) @RequestParam Integer userId) {
        return HttpResult.back(userService.getRolesByUserId(userId));
    }

    @Operation(summary = "绑定用户角色")
    @PostMapping("/addRole")
    public HttpResult<Void> addRole(
            @Parameter(description = "用户 ID", required = true) @RequestParam Integer userId,
            @Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        userService.addRole(userId, roleId);
        return HttpResult.back();
    }

    @Operation(summary = "解绑用户角色")
    @PostMapping("/deleteRole")
    public HttpResult<Void> deleteRole(
            @Parameter(description = "用户 ID", required = true) @RequestParam Integer userId,
            @Parameter(description = "角色 ID", required = true) @RequestParam Integer roleId) {
        userService.deleteRole(userId, roleId);
        return HttpResult.back();
    }

    @Operation(summary = "重置用户密码")
    @PostMapping("/resetPassword")
    public HttpResult<Void> resetPassword(@Parameter(description = "用户 ID", required = true) @RequestParam Integer userId) {
        userService.resetPassword(userId);
        return HttpResult.back();
    }

    @Operation(summary = "用户已绑定机构")
    @GetMapping("/orgs")
    public HttpResult<List<OrgVO>> orgs(@Parameter(description = "用户 ID", required = true) @RequestParam Integer userId) {
        return HttpResult.back(userService.getOrgsByUserId(userId));
    }

    @Operation(summary = "绑定用户机构")
    @PostMapping("/addOrg")
    public HttpResult<Void> addOrg(
            @Parameter(description = "用户 ID", required = true) @RequestParam Integer userId,
            @Parameter(description = "机构 ID", required = true) @RequestParam Integer orgId) {
        userService.addOrg(userId, orgId);
        return HttpResult.back();
    }

    @Operation(summary = "解绑用户机构")
    @PostMapping("/deleteOrg")
    public HttpResult<Void> deleteOrg(
            @Parameter(description = "用户 ID", required = true) @RequestParam Integer userId,
            @Parameter(description = "机构 ID", required = true) @RequestParam Integer orgId) {
        userService.deleteOrg(userId, orgId);
        return HttpResult.back();
    }

    @Operation(summary = "动态人员选择器")
    @GetMapping("/selectorUserWithInfo")
    public HttpResult<List<UserSelectorVO>> selectorUserWithInfo(
            @Parameter(description = "搜索关键字（用户名或昵称，不传或传空串返回默认前 10 条）")
            @RequestParam(required = false) String search) {
        return HttpResult.back(userService.selectorUserWithInfo(search));
    }

    @Operation(summary = "动态人员选择器按 ID 回显")
    @PostMapping("/selectorInitByIds")
    public HttpResult<List<UserSelectorVO>> selectorInitByIds(@RequestBody(required = false) List<Integer> ids) {
        return HttpResult.back(userService.selectorInitByIds(ids));
    }

    @Operation(summary = "按部门/角色/关键字范围筛选人员选择器")
    @PostMapping("/selectorByScope")
    public HttpResult<List<UserSelectorVO>> selectorByScope(@RequestBody(required = false) UserScopeSelectorDTO dto) {
        return HttpResult.back(userService.selectorByScope(dto));
    }

}

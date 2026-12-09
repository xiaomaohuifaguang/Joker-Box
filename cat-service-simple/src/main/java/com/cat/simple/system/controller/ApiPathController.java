package com.cat.simple.system.controller;

import com.cat.common.model.Cascade;
import com.cat.common.model.SelectOption;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.system.config.ApiPathScanner;
import com.cat.simple.system.model.dto.ApiPathQueryDTO;
import com.cat.simple.system.model.dto.ApiPathSaveDTO;
import com.cat.simple.system.model.dto.ApiPathUpdateDTO;
import com.cat.simple.system.model.vo.ApiPathVO;
import com.cat.simple.system.service.ApiPathService;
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
 * API 路径管理接口
 */
@Tag(name = "API路径管理")
@Validated
@RestController
@RequestMapping("/apiPath")
@RequiredArgsConstructor
public class ApiPathController {

    private final ApiPathService apiPathService;
    private final ApiPathScanner apiPathScanner;

    @Operation(summary = "扫描并同步当前服务API路径")
    @PostMapping("/sync")
    public HttpResult<Integer> sync() {
        return HttpResult.back(apiPathScanner.syncCurrentServer());
    }

    @Operation(summary = "全量保存API路径")
    @PostMapping("/saveBatch")
    public HttpResult<Void> saveBatch(
            @Parameter(description = "服务名称（spring.application.name）", required = true)
            @NotBlank(message = "服务名称不能为空") @RequestParam String server,
            @Valid @RequestBody List<ApiPathSaveDTO> apiPaths) {
        apiPathService.saveBatch(server, apiPaths);
        return HttpResult.back();
    }

    @Operation(summary = "更新API路径白名单")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody ApiPathUpdateDTO dto) {
        apiPathService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "分页查询API路径")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<ApiPathVO>> queryPage(@RequestBody(required = false) ApiPathQueryDTO query) {
        return HttpResult.back(apiPathService.queryPage(query));
    }

    @Operation(summary = "API路径详情")
    @GetMapping("/info")
    public HttpResult<ApiPathVO> info(
            @Parameter(description = "服务名称", required = true) @NotBlank(message = "服务名称不能为空") @RequestParam String server,
            @Parameter(description = "API 路径", required = true) @NotBlank(message = "API路径不能为空") @RequestParam String path) {
        return HttpResult.back(apiPathService.info(server, path));
    }

    @Operation(summary = "服务/分组选择器")
    @GetMapping("/selector")
    public HttpResult<List<SelectOption>> selector(
            @Parameter(description = "服务名称（不传查服务列表，传则查该服务下的分组列表）")
            @RequestParam(required = false) String server) {
        return HttpResult.back(apiPathService.selector(server));
    }

    @Operation(summary = "服务-分组级联列表")
    @GetMapping("/cascadeServerGroup")
    public HttpResult<List<Cascade>> cascadeServerGroup() {
        return HttpResult.back(apiPathService.cascadeServerGroup());
    }

}

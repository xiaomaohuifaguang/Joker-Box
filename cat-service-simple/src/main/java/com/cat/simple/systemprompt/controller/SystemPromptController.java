package com.cat.simple.systemprompt.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.systemprompt.model.dto.SystemPromptCreateDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptQueryDTO;
import com.cat.simple.systemprompt.model.dto.SystemPromptUpdateDTO;
import com.cat.simple.systemprompt.model.vo.SystemPromptVO;
import com.cat.simple.systemprompt.service.SystemPromptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
 * 系统提示管理接口（含后台维护与前端生效提示查询）
 */
@Tag(name = "系统提示")
@Validated
@RestController
@RequestMapping("/systemPrompt")
@RequiredArgsConstructor
public class SystemPromptController {

    private final SystemPromptService systemPromptService;

    @Operation(summary = "新增系统提示")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody SystemPromptCreateDTO dto) {
        return HttpResult.back(systemPromptService.add(dto));
    }

    @Operation(summary = "修改系统提示")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody SystemPromptUpdateDTO dto) {
        systemPromptService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "删除系统提示")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "系统提示 ID", required = true) @NotNull(message = "系统提示 ID 不能为空") @RequestParam Integer id) {
        systemPromptService.remove(id);
        return HttpResult.back();
    }

    @Operation(summary = "系统提示详情")
    @GetMapping("/info")
    public HttpResult<SystemPromptVO> info(
            @Parameter(description = "系统提示 ID", required = true) @NotNull(message = "系统提示 ID 不能为空") @RequestParam Integer id) {
        return HttpResult.back(systemPromptService.info(id));
    }

    @Operation(summary = "分页查询系统提示")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<SystemPromptVO>> queryPage(@RequestBody(required = false) SystemPromptQueryDTO query) {
        return HttpResult.back(systemPromptService.queryPage(query));
    }

    @Operation(summary = "查询当前生效的系统提示")
    @GetMapping("/active")
    public HttpResult<List<SystemPromptVO>> active() {
        return HttpResult.back(systemPromptService.listActive());
    }

}

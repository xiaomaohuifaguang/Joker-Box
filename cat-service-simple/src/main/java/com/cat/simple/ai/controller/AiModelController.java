package com.cat.simple.ai.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.model.dto.AiModelCreateDTO;
import com.cat.simple.ai.model.dto.AiModelQueryDTO;
import com.cat.simple.ai.model.dto.AiModelUpdateDTO;
import com.cat.simple.ai.model.vo.AiModelVO;
import com.cat.simple.ai.service.AiModelService;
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

import java.util.Map;

/**
 * AI 模型管理接口
 */
@Tag(name = "AI 模型管理")
@Validated
@RestController
@RequestMapping("/ai/model")
@RequiredArgsConstructor
public class AiModelController {

    private final AiModelService aiModelService;

    @Operation(summary = "新增模型")
    @PostMapping("/add")
    public HttpResult<String> add(@Valid @RequestBody AiModelCreateDTO dto) {
        return HttpResult.back(aiModelService.add(dto));
    }

    @Operation(summary = "删除模型")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "模型 ID", required = true) @NotBlank(message = "模型 ID 不能为空") @RequestParam String id) {
        aiModelService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改模型")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody AiModelUpdateDTO dto) {
        aiModelService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "模型详情")
    @GetMapping("/info")
    public HttpResult<AiModelVO> info(
            @Parameter(description = "模型 ID", required = true) @NotBlank(message = "模型 ID 不能为空") @RequestParam String id) {
        return HttpResult.back(aiModelService.info(id));
    }

    @Operation(summary = "分页查询模型")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<AiModelVO>> queryPage(@RequestBody(required = false) AiModelQueryDTO query) {
        return HttpResult.back(aiModelService.queryPage(query));
    }

    @Operation(summary = "查询默认模型配置")
    @GetMapping("/defaultModelSettings")
    public HttpResult<Map<String, AiModelVO>> defaultModelSettings() {
        return HttpResult.back(aiModelService.defaultModelSettings());
    }

    @Operation(summary = "设置默认模型")
    @PostMapping("/setDefaultModel")
    public HttpResult<Void> setDefaultModel(
            @Parameter(description = "模型类型（CHAT / EMBEDDING）", required = true) @NotBlank(message = "模型类型不能为空") @RequestParam String type,
            @Parameter(description = "模型 ID", required = true) @NotBlank(message = "模型 ID 不能为空") @RequestParam String modelId) {
        aiModelService.setDefaultModel(type, modelId);
        return HttpResult.back();
    }

    @Operation(summary = "解绑默认模型")
    @PostMapping("/clearDefaultModel")
    public HttpResult<Void> clearDefaultModel(
            @Parameter(description = "模型类型（CHAT / EMBEDDING）", required = true) @NotBlank(message = "模型类型不能为空") @RequestParam String type) {
        aiModelService.clearDefaultModel(type);
        return HttpResult.back();
    }

}

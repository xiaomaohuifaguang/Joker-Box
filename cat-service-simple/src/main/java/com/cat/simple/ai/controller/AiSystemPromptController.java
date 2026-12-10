package com.cat.simple.ai.controller;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.model.dto.AiSystemPromptCreateDTO;
import com.cat.simple.ai.model.dto.AiSystemPromptUpdateDTO;
import com.cat.simple.ai.model.vo.AiSystemPromptVO;
import com.cat.simple.ai.service.AiSystemPromptService;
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

/**
 * AI 系统级提示词管理接口
 */
@Tag(name = "AI 系统提示词管理")
@Validated
@RestController
@RequestMapping("/ai/systemPrompt")
@RequiredArgsConstructor
public class AiSystemPromptController {

    private final AiSystemPromptService aiSystemPromptService;

    @Operation(summary = "新增系统提示词")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody AiSystemPromptCreateDTO dto) {
        return HttpResult.back(aiSystemPromptService.add(dto));
    }

    @Operation(summary = "删除系统提示词")
    @PostMapping("/delete")
    public HttpResult<Void> delete(@Parameter(description = "提示词 ID", required = true) @RequestParam Integer id) {
        aiSystemPromptService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改系统提示词")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody AiSystemPromptUpdateDTO dto) {
        aiSystemPromptService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "系统提示词详情")
    @GetMapping("/info")
    public HttpResult<AiSystemPromptVO> info(@Parameter(description = "提示词 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(aiSystemPromptService.info(id));
    }

    @Operation(summary = "分页查询系统提示词")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<AiSystemPromptVO>> queryPage(@RequestBody(required = false) PageQuery query) {
        return HttpResult.back(aiSystemPromptService.queryPage(query));
    }

}

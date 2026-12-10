package com.cat.simple.ai.controller;

import com.cat.common.model.page.PageQuery;
import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.ai.model.dto.AiProviderCreateDTO;
import com.cat.simple.ai.model.dto.AiProviderUpdateDTO;
import com.cat.simple.ai.model.vo.AiProviderVO;
import com.cat.simple.ai.service.AiProviderService;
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
 * AI 供应商管理接口
 */
@Tag(name = "AI 供应商管理")
@Validated
@RestController
@RequestMapping("/ai/provider")
@RequiredArgsConstructor
public class AiProviderController {

    private final AiProviderService aiProviderService;

    @Operation(summary = "新增供应商")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody AiProviderCreateDTO dto) {
        return HttpResult.back(aiProviderService.add(dto));
    }

    @Operation(summary = "删除供应商")
    @PostMapping("/remove")
    public HttpResult<Void> remove(@Parameter(description = "供应商 ID", required = true) @RequestParam Integer id) {
        aiProviderService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改供应商")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody AiProviderUpdateDTO dto) {
        aiProviderService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "供应商详情")
    @GetMapping("/info")
    public HttpResult<AiProviderVO> info(@Parameter(description = "供应商 ID", required = true) @RequestParam Integer id) {
        return HttpResult.back(aiProviderService.info(id));
    }

    @Operation(summary = "分页查询供应商")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<AiProviderVO>> queryPage(@RequestBody(required = false) PageQuery query) {
        return HttpResult.back(aiProviderService.queryPage(query));
    }

}

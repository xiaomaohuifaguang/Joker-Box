package com.cat.simple.codetable.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.codetable.model.dto.CodeTableCreateDTO;
import com.cat.simple.codetable.model.dto.CodeTableQueryDTO;
import com.cat.simple.codetable.model.dto.CodeTableUpdateDTO;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
import com.cat.simple.codetable.model.vo.CodeTableVO;
import com.cat.simple.codetable.service.CodeTableService;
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
 * 码表管理接口
 */
@Tag(name = "码表管理")
@Validated
@RestController
@RequestMapping("/code-table")
@RequiredArgsConstructor
public class CodeTableController {

    private final CodeTableService codeTableService;

    @Operation(summary = "码表分页")
    @PostMapping("/page")
    public HttpResult<PageResult<CodeTableVO>> page(@RequestBody(required = false) CodeTableQueryDTO query) {
        return HttpResult.back(codeTableService.page(query));
    }

    @Operation(summary = "新增码表")
    @PostMapping("/add")
    public HttpResult<CodeTableVO> add(@Valid @RequestBody CodeTableCreateDTO dto) {
        return HttpResult.back(codeTableService.addTable(dto));
    }

    @Operation(summary = "更新码表")
    @PostMapping("/update")
    public HttpResult<CodeTableVO> update(@Valid @RequestBody CodeTableUpdateDTO dto) {
        return HttpResult.back(codeTableService.updateTable(dto));
    }

    @Operation(summary = "删除码表")
    @PostMapping("/delete")
    public HttpResult<Void> delete(
            @Parameter(description = "码表 ID", required = true) @NotBlank(message = "码表id不能为空") @RequestParam String id) {
        codeTableService.deleteTable(id);
        return HttpResult.back();
    }

    @Operation(summary = "码表详情")
    @GetMapping("/detail")
    public HttpResult<CodeTableVO> detail(
            @Parameter(description = "码表 ID", required = true) @NotBlank(message = "码表id不能为空") @RequestParam String id) {
        return HttpResult.back(codeTableService.detailTable(id));
    }

    @Operation(summary = "码表选项")
    @GetMapping("/options")
    public HttpResult<List<CodeOptionVO>> options(
            @Parameter(description = "码表编码", required = true) @NotBlank(message = "码表编码不能为空") @RequestParam String code) {
        return HttpResult.back(codeTableService.options(code));
    }

}

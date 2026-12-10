package com.cat.simple.codetable.controller;

import com.cat.common.model.response.HttpResult;
import com.cat.simple.codetable.model.dto.CodeItemCreateDTO;
import com.cat.simple.codetable.model.dto.CodeItemQueryDTO;
import com.cat.simple.codetable.model.dto.CodeItemUpdateDTO;
import com.cat.simple.codetable.model.vo.CodeItemVO;
import com.cat.simple.codetable.model.vo.CodeOptionVO;
import com.cat.simple.codetable.service.CodeTableService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 码表项管理接口
 */
@Tag(name = "码表项管理")
@Validated
@RestController
@RequestMapping("/code-item")
@RequiredArgsConstructor
public class CodeItemController {

    private final CodeTableService codeTableService;

    @Operation(summary = "码表项列表")
    @PostMapping("/list")
    public HttpResult<List<CodeItemVO>> list(@Valid @RequestBody CodeItemQueryDTO query) {
        return HttpResult.back(codeTableService.listItems(query));
    }

    @Operation(summary = "新增码表项")
    @PostMapping("/add")
    public HttpResult<CodeItemVO> add(@Valid @RequestBody CodeItemCreateDTO dto) {
        return HttpResult.back(codeTableService.addItem(dto));
    }

    @Operation(summary = "更新码表项")
    @PostMapping("/update")
    public HttpResult<CodeItemVO> update(@Valid @RequestBody CodeItemUpdateDTO dto) {
        return HttpResult.back(codeTableService.updateItem(dto));
    }

    @Operation(summary = "删除码表项")
    @PostMapping("/delete")
    public HttpResult<Void> delete(
            @Parameter(description = "码表项 ID", required = true) @NotBlank(message = "码表项id不能为空") @RequestParam String id) {
        codeTableService.deleteItem(id);
        return HttpResult.back();
    }

    @Operation(summary = "码表项树")
    @PostMapping("/tree")
    public HttpResult<List<CodeOptionVO>> tree(@Valid @RequestBody CodeItemQueryDTO query) {
        return HttpResult.back(codeTableService.treeItems(query));
    }

}

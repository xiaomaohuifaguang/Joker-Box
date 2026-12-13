package com.cat.simple.form.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldTemplateUpdateDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldTemplateVO;
import com.cat.simple.form.service.DynamicFormFieldTemplateService;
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

/**
 * 动态表单字段模板管理接口
 */
@Tag(name = "字段模板管理")
@Validated
@RestController
@RequestMapping("/dynamicFormFieldTemplate")
@RequiredArgsConstructor
public class DynamicFormFieldTemplateController {

    private final DynamicFormFieldTemplateService dynamicFormFieldTemplateService;

    @Operation(summary = "新增字段模板")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody DynamicFormFieldTemplateCreateDTO dto) {
        return HttpResult.back(dynamicFormFieldTemplateService.add(dto));
    }

    @Operation(summary = "删除字段模板")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "字段模板 ID", required = true)
            @NotNull(message = "字段模板 ID 不能为空")
            @RequestParam Integer id) {
        dynamicFormFieldTemplateService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改字段模板")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody DynamicFormFieldTemplateUpdateDTO dto) {
        dynamicFormFieldTemplateService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "字段模板详情")
    @GetMapping("/info")
    public HttpResult<DynamicFormFieldTemplateVO> info(
            @Parameter(description = "字段模板 ID", required = true)
            @NotNull(message = "字段模板 ID 不能为空")
            @RequestParam Integer id) {
        return HttpResult.back(dynamicFormFieldTemplateService.info(id));
    }

    @Operation(summary = "分页查询字段模板")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<DynamicFormFieldTemplateVO>> queryPage(
            @RequestBody(required = false) DynamicFormFieldTemplateQueryDTO query) {
        return HttpResult.back(dynamicFormFieldTemplateService.queryPage(query));
    }

}

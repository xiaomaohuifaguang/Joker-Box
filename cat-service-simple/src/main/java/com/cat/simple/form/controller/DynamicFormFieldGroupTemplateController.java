package com.cat.simple.form.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormFieldGroupTemplateUpdateDTO;
import com.cat.simple.form.model.vo.DynamicFormFieldGroupTemplateVO;
import com.cat.simple.form.service.DynamicFormFieldGroupTemplateService;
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
 * 动态表单字段分组模板管理接口
 */
@Tag(name = "字段分组模板管理")
@Validated
@RestController
@RequestMapping("/dynamicFormFieldGroupTemplate")
@RequiredArgsConstructor
public class DynamicFormFieldGroupTemplateController {

    private final DynamicFormFieldGroupTemplateService dynamicFormFieldGroupTemplateService;

    @Operation(summary = "新增字段分组模板")
    @PostMapping("/add")
    public HttpResult<Integer> add(@Valid @RequestBody DynamicFormFieldGroupTemplateCreateDTO dto) {
        return HttpResult.back(dynamicFormFieldGroupTemplateService.add(dto));
    }

    @Operation(summary = "删除字段分组模板")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "字段分组模板 ID", required = true)
            @NotNull(message = "字段分组模板 ID 不能为空")
            @RequestParam Integer id) {
        dynamicFormFieldGroupTemplateService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改字段分组模板")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody DynamicFormFieldGroupTemplateUpdateDTO dto) {
        dynamicFormFieldGroupTemplateService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "字段分组模板详情")
    @GetMapping("/info")
    public HttpResult<DynamicFormFieldGroupTemplateVO> info(
            @Parameter(description = "字段分组模板 ID", required = true)
            @NotNull(message = "字段分组模板 ID 不能为空")
            @RequestParam Integer id) {
        return HttpResult.back(dynamicFormFieldGroupTemplateService.info(id));
    }

    @Operation(summary = "分页查询字段分组模板")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<DynamicFormFieldGroupTemplateVO>> queryPage(
            @RequestBody(required = false) DynamicFormFieldGroupTemplateQueryDTO query) {
        return HttpResult.back(dynamicFormFieldGroupTemplateService.queryPage(query));
    }

}

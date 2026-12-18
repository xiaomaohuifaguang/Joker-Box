package com.cat.simple.form.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import com.cat.simple.form.field.model.FieldTypeDescriptor;
import com.cat.simple.form.model.dto.CustomFieldActionDTO;
import com.cat.simple.form.model.dto.DynamicFormCreateDTO;
import com.cat.simple.form.model.dto.DynamicFormQueryDTO;
import com.cat.simple.form.model.dto.DynamicFormUpdateDTO;
import com.cat.simple.form.model.dto.FormDataSubmitDTO;
import com.cat.simple.form.model.vo.DynamicFormInstanceVO;
import com.cat.simple.form.model.vo.DynamicFormPublishedVersionVO;
import com.cat.simple.form.model.vo.DynamicFormVO;
import com.cat.simple.form.service.DynamicFormService;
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
 * 动态表单定义、发布与表单实例管理接口
 */
@Tag(name = "动态表单")
@Validated
@RestController
@RequestMapping("/dynamicForm")
@RequiredArgsConstructor
public class DynamicFormController {

    private final DynamicFormService dynamicFormService;

    @Operation(summary = "新增动态表单草稿")
    @PostMapping("/add")
    public HttpResult<String> add(@Valid @RequestBody DynamicFormCreateDTO dto) {
        return HttpResult.back(dynamicFormService.add(dto));
    }

    @Operation(summary = "删除草稿态动态表单")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "表单 ID", required = true)
            @NotBlank(message = "表单 ID 不能为空")
            @RequestParam String id) {
        dynamicFormService.delete(id);
        return HttpResult.back();
    }

    @Operation(summary = "修改草稿态或已停用动态表单")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody DynamicFormUpdateDTO dto) {
        dynamicFormService.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "查询动态表单详情（支持按版本号查看历史快照及可选解析动态默认值）")
    @GetMapping("/info")
    public HttpResult<DynamicFormVO> info(
            @Parameter(description = "表单 ID", required = true)
            @NotBlank(message = "表单 ID 不能为空")
            @RequestParam String id,
            @Parameter(description = "版本号（已发布表单留空时默认取当前线上版本；草稿/已停用留空默认取 DRAFT）")
            @RequestParam(required = false) String version,
            @Parameter(description = "是否解析动态默认值并水合默认展示信息（设计态默认 false，填报态传 true）")
            @RequestParam(required = false, defaultValue = "false") boolean resolveDefault) {
        return HttpResult.back(dynamicFormService.info(id, version, resolveDefault));
    }

    @Operation(summary = "查询动态表单全部字段类型元数据（含基础字段与已注册自定义组件）")
    @GetMapping("/fieldTypes")
    public HttpResult<List<FieldTypeDescriptor>> fieldTypes() {
        return HttpResult.back(dynamicFormService.listFieldTypes());
    }

    @Operation(summary = "执行自定义组件字段通用后端动作")
    @PostMapping("/custom/action")
    public HttpResult<Object> customAction(@Valid @RequestBody CustomFieldActionDTO dto) {
        return HttpResult.back(dynamicFormService.executeCustomAction(dto));
    }

    @Operation(summary = "分页查询动态表单列表")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<DynamicFormVO>> queryPage(
            @RequestBody(required = false) DynamicFormQueryDTO query) {
        return HttpResult.back(dynamicFormService.queryPage(query));
    }

    @Operation(summary = "发布动态表单（返回新版本号）")
    @PostMapping("/deploy")
    public HttpResult<String> deploy(
            @Parameter(description = "表单 ID", required = true)
            @NotBlank(message = "表单 ID 不能为空")
            @RequestParam String formId) {
        return HttpResult.back(dynamicFormService.deploy(formId));
    }

    @Operation(summary = "停用已发布动态表单")
    @PostMapping("/stop")
    public HttpResult<Void> stop(
            @Parameter(description = "表单 ID", required = true)
            @NotBlank(message = "表单 ID 不能为空")
            @RequestParam String formId) {
        dynamicFormService.stop(formId);
        return HttpResult.back();
    }

    @Operation(summary = "提交表单填报数据（返回表单实例 ID）")
    @PostMapping("/submit")
    public HttpResult<String> submit(@Valid @RequestBody FormDataSubmitDTO dto) {
        return HttpResult.back(dynamicFormService.submit(dto));
    }

    @Operation(summary = "查询已发布表单列表及其历史版本")
    @GetMapping("/publishedForms")
    public HttpResult<List<DynamicFormPublishedVersionVO>> publishedForms(
            @Parameter(description = "表单 ID（留空时查询全部已发布表单）")
            @RequestParam(required = false) String formId) {
        return HttpResult.back(dynamicFormService.publishedForms(formId));
    }

    @Operation(summary = "分页查询表单实例列表")
    @PostMapping("/instance/queryPage")
    public HttpResult<PageResult<DynamicFormInstanceVO>> queryPageInstance(
            @RequestBody(required = false) DynamicFormQueryDTO query) {
        return HttpResult.back(dynamicFormService.queryPageInstance(query));
    }

    @Operation(summary = "查询表单实例详情（含表单结构与各字段回填值）")
    @GetMapping("/instance/info")
    public HttpResult<DynamicFormVO> infoInstance(
            @Parameter(description = "表单实例 ID", required = true)
            @NotBlank(message = "表单实例 ID 不能为空")
            @RequestParam String formInstanceId) {
        return HttpResult.back(dynamicFormService.infoInstance(formInstanceId));
    }

}

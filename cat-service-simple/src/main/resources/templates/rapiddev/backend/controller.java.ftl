package ${domainFullPackage}.controller;

import com.cat.common.model.page.PageResult;
import com.cat.common.model.response.HttpResult;
import ${domainFullPackage}.model.dto.${entityName}CreateDTO;
import ${domainFullPackage}.model.dto.${entityName}QueryDTO;
import ${domainFullPackage}.model.dto.${entityName}UpdateDTO;
import ${domainFullPackage}.model.vo.${entityName}VO;
import ${domainFullPackage}.service.${entityName}Service;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
<#if primaryKey.javaType == "String">
import jakarta.validation.constraints.NotBlank;
<#else>
import jakarta.validation.constraints.NotNull;
</#if>
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * ${tableComment}管理接口
 */
@Tag(name = "${tableComment}管理")
@Validated
@RestController
@RequestMapping("${routePath}")
@RequiredArgsConstructor
public class ${entityName}Controller {

    private final ${entityName}Service ${entityVarName}Service;

    @Operation(summary = "新增${tableComment}")
    @PostMapping("/add")
    public HttpResult<${primaryKey.javaType}> add(@Valid @RequestBody ${entityName}CreateDTO dto) {
        return HttpResult.back(${entityVarName}Service.add(dto));
    }

    @Operation(summary = "删除${tableComment}")
    @PostMapping("/remove")
    public HttpResult<Void> remove(
            @Parameter(description = "${primaryKey.comment}", required = true)
<#if primaryKey.javaType == "String">
            @NotBlank(message = "${primaryKey.comment}不能为空")
<#else>
            @NotNull(message = "${primaryKey.comment}不能为空")
</#if>
            @RequestParam ${primaryKey.javaType} ${primaryKey.fieldName}) {
        ${entityVarName}Service.delete(${primaryKey.fieldName});
        return HttpResult.back();
    }

    @Operation(summary = "修改${tableComment}")
    @PostMapping("/update")
    public HttpResult<Void> update(@Valid @RequestBody ${entityName}UpdateDTO dto) {
        ${entityVarName}Service.update(dto);
        return HttpResult.back();
    }

    @Operation(summary = "${tableComment}详情")
    @GetMapping("/info")
    public HttpResult<${entityName}VO> info(
            @Parameter(description = "${primaryKey.comment}", required = true)
<#if primaryKey.javaType == "String">
            @NotBlank(message = "${primaryKey.comment}不能为空")
<#else>
            @NotNull(message = "${primaryKey.comment}不能为空")
</#if>
            @RequestParam ${primaryKey.javaType} ${primaryKey.fieldName}) {
        return HttpResult.back(${entityVarName}Service.info(${primaryKey.fieldName}));
    }

    @Operation(summary = "分页查询${tableComment}")
    @PostMapping("/queryPage")
    public HttpResult<PageResult<${entityName}VO>> queryPage(@RequestBody(required = false) ${entityName}QueryDTO query) {
        return HttpResult.back(${entityVarName}Service.queryPage(query));
    }

}

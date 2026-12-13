package ${domainFullPackage}.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
<#assign needNotBlank = false>
<#assign needNotNull = false>
<#list createFields as f>
<#if !f.nullable>
<#if f.javaType == "String"><#assign needNotBlank = true><#else><#assign needNotNull = true></#if>
</#if>
</#list>
<#if needNotBlank>
import jakarta.validation.constraints.NotBlank;
</#if>
<#if needNotNull>
import jakarta.validation.constraints.NotNull;
</#if>
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
<#list createDtoImports as pkg>
import ${pkg};
</#list>

/**
 * 新增${tableComment}请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "新增${tableComment}请求参数")
public class ${entityName}CreateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
<#list createFields as field>

<#if !field.nullable>
<#if field.javaType == "String">
    @NotBlank(message = "${field.comment}不能为空")
<#else>
    @NotNull(message = "${field.comment}不能为空")
</#if>
    @Schema(description = "${field.comment}", requiredMode = Schema.RequiredMode.REQUIRED)
<#else>
    @Schema(description = "${field.comment}")
</#if>
    private ${field.javaType} ${field.fieldName};
</#list>

}

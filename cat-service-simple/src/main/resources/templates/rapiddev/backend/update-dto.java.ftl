package ${domainFullPackage}.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
<#assign needNotBlank = (primaryKey.javaType == "String")>
<#assign needNotNull = (primaryKey.javaType != "String")>
<#list updateFields as f>
<#if !f.nullable && !f.sensitive>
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
<#list updateDtoImports as pkg>
import ${pkg};
</#list>

/**
 * 修改${tableComment}请求参数
 */
@Data
@Accessors(chain = true)
@Schema(description = "修改${tableComment}请求参数")
public class ${entityName}UpdateDTO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

<#if primaryKey.javaType == "String">
    @NotBlank(message = "${primaryKey.comment}不能为空")
<#else>
    @NotNull(message = "${primaryKey.comment}不能为空")
</#if>
    @Schema(description = "${primaryKey.comment}", requiredMode = Schema.RequiredMode.REQUIRED)
    private ${primaryKey.javaType} ${primaryKey.fieldName};
<#list updateFields as field>

<#if !field.nullable && !field.sensitive>
<#if field.javaType == "String">
    @NotBlank(message = "${field.comment}不能为空")
<#else>
    @NotNull(message = "${field.comment}不能为空")
</#if>
    @Schema(description = "${field.comment}", requiredMode = Schema.RequiredMode.REQUIRED)
<#else>
    @Schema(description = "${field.comment}<#if field.sensitive>（留空则保留原值）</#if>")
</#if>
    private ${field.javaType} ${field.fieldName};
</#list>

}

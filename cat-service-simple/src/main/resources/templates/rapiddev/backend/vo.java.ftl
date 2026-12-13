package ${domainFullPackage}.model.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
<#list voImports as pkg>
import ${pkg};
</#list>

/**
 * ${tableComment}视图对象
 */
@Data
@Accessors(chain = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "${tableComment}视图对象")
public class ${entityName}VO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
<#list voFields as field>

    @Schema(description = "${field.comment}")
    private ${field.javaType} ${field.fieldName};
</#list>

}

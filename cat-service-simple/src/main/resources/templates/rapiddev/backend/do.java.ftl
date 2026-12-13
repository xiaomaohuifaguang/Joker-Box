package ${domainFullPackage}.model.entity;

<#if hasLogicDelete || hasCreateTime || hasUpdateTime>
import com.baomidou.mybatisplus.annotation.FieldFill;
import com.baomidou.mybatisplus.annotation.TableField;
</#if>
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
<#if hasLogicDelete>
import com.baomidou.mybatisplus.annotation.TableLogic;
</#if>
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
<#list doImports as pkg>
import ${pkg};
</#list>

/**
 * ${tableComment}持久化对象（映射表 {@code ${tableName}}）
 */
@Data
@Accessors(chain = true)
@TableName("${tableName}")
public class ${entityName}DO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;
<#list fields as field>

    /**
     * ${field.comment}
     */
<#if field.primaryKey>
<#if field.autoIncrement>
    @TableId(value = "${field.columnName}", type = IdType.AUTO)
<#else>
    @TableId(value = "${field.columnName}", type = IdType.ASSIGN_ID)
</#if>
<#elseif field.logicDelete>
    @TableLogic
    @TableField(fill = FieldFill.INSERT)
<#elseif field.createTimeField>
    @TableField(fill = FieldFill.INSERT)
<#elseif field.updateTimeField>
    @TableField(fill = FieldFill.INSERT_UPDATE)
</#if>
    private ${field.javaType} ${field.fieldName};
</#list>

}

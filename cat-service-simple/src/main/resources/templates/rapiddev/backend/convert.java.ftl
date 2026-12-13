package ${domainFullPackage}.model.convert;

import ${domainFullPackage}.model.dto.${entityName}CreateDTO;
import ${domainFullPackage}.model.entity.${entityName}DO;
import ${domainFullPackage}.model.vo.${entityName}VO;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.factory.Mappers;

/**
 * ${tableComment}模型转换器
 */
@Mapper
public interface ${entityName}Convert {

    ${entityName}Convert INSTANCE = Mappers.getMapper(${entityName}Convert.class);

<#list fields as field>
<#assign inCreate = false>
<#list createFields as cf>
<#if cf.fieldName == field.fieldName><#assign inCreate = true></#if>
</#list>
<#if !inCreate>
    @Mapping(target = "${field.fieldName}", ignore = true)
</#if>
</#list>
    ${entityName}DO toDO(${entityName}CreateDTO dto);

    ${entityName}VO toVO(${entityName}DO entity);

}

<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="${domainFullPackage}.mapper.${entityName}Mapper">

    <select id="select${entityName}Page" resultType="${domainFullPackage}.model.entity.${entityName}DO">
        SELECT
<#list fields as field>
            ${field.columnName}<#if field_has_next>,</#if>
</#list>
        FROM ${tableName}
        <where>
<#if hasLogicDelete>
            AND deleted = '0'
</#if>
<#if searchableFields?size gt 0>
            <if test="query != null and query.search != null and query.search != ''">
                AND (
<#list searchableFields as sf>
                    ${sf.columnName} LIKE CONCAT('%', ${r"#{query.search}"}, '%')<#if sf_has_next>
                    OR</#if>
</#list>
                )
            </if>
</#if>
        </where>
        ORDER BY ${primaryKey.columnName} DESC
    </select>

</mapper>

// ${tableComment}管理相关类型（对应 ${routePath}/* 接口）。

/** 列表与详情视图对象（${entityName}VO）。 */
export interface ${entityName} {
<#list voFields as field>
  /** ${field.comment}<#if field.dataType == "date">（yyyy-MM-dd）<#elseif field.dataType == "time">（HH:mm:ss）<#elseif field.dataType == "datetime" || field.dataType == "timestamp">（yyyy-MM-dd HH:mm:ss）<#elseif field.largeText>（大文本，列表默认隐藏）</#if> */
  ${field.fieldName}<#if !field.primaryKey && (field.nullable || field.createTimeField || field.updateTimeField)>?</#if>: ${field.tsType};
</#list>
}

/** 分页查询参数（POST ${routePath}/queryPage body）。 */
export interface ${entityName}PageParam {
  search?: string;
  current: number;
  size: number;
}

/** 新增请求体（POST ${routePath}/add body）。 */
export interface ${entityName}CreatePayload {
<#list createFields as field>
  /** ${field.comment} */
  ${field.fieldName}<#if !field.primaryKey && field.nullable>?</#if>: ${field.tsType};
</#list>
}

/** 修改请求体（POST ${routePath}/update body）。 */
export interface ${entityName}UpdatePayload {
  /** ${primaryKey.comment} */
  ${primaryKey.fieldName}: ${primaryKey.tsType};
<#list updateFields as field>
  /** ${field.comment}<#if field.sensitive>（留空则保留原值）</#if> */
  ${field.fieldName}<#if field.nullable || field.sensitive>?</#if>: ${field.tsType};
</#list>
}

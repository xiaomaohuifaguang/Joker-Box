import { api } from "@/lib/api";
import type {
  ${entityName},
  ${entityName}CreatePayload,
  ${entityName}PageParam,
  ${entityName}UpdatePayload,
  Page,
} from "@/types";

// ${tableComment}管理接口（${routePath}/*）。
// info 走 GET query，remove 走 POST query，其余 POST + JSON body；业务错误由 client 抛 ApiError。

// 分页查询：POST ${routePath}/queryPage，JSON body。
export async function query${entityName}Page(
  params: ${entityName}PageParam,
): Promise<Page<${entityName}>> {
  const { data } = await api.post<Page<${entityName}>>("${routePath}/queryPage", {
    body: params,
  });
  return data;
}

// 详情：GET ${routePath}/info?${primaryKey.fieldName}=，query 传参（编辑回填用）。
export async function get${entityName}Info(
  ${primaryKey.fieldName}: ${primaryKey.tsType},
): Promise<${entityName}> {
  const { data } = await api.get<${entityName}>("${routePath}/info", { ${primaryKey.fieldName} });
  return data;
}

// 新增：POST ${routePath}/add，JSON body，返回新主键。
export async function add${entityName}(
  payload: ${entityName}CreatePayload,
): Promise<${primaryKey.tsType}> {
  const { data } = await api.post<${primaryKey.tsType}>("${routePath}/add", { body: payload });
  return data;
}

// 修改：POST ${routePath}/update，JSON body。
export async function update${entityName}(
  payload: ${entityName}UpdatePayload,
): Promise<void> {
  await api.post<unknown>("${routePath}/update", { body: payload });
}

// 删除：POST ${routePath}/remove?${primaryKey.fieldName}=，query 传参。
export async function remove${entityName}(
  ${primaryKey.fieldName}: ${primaryKey.tsType},
): Promise<void> {
  await api.post<unknown>("${routePath}/remove", { params: { ${primaryKey.fieldName} } });
}

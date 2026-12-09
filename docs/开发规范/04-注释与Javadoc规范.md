# 04 - 注释与 Javadoc 规范

本规范统一适用于全仓库所有 `cat-common-*` 与 `cat-service-*` 代码。

## 1. 三条核心原则

1. **`【红线】` 写 Why（动机与契约），不复述 What（代码字面）**：注释应解释业务规则、副作用（例如清哪些缓存、是否有事务要求）、安全边界、并发约束或反直觉取舍；严禁为读代码一眼即懂的语句写废话注释。
2. **`【红线】` 单一真相源，严禁重复注释**：
   - DTO / VO 字段已有 `@Schema(description = "...")` 时，**不得**在其上方重复写同义的 `/** 字段名 */`；
   - Controller 接口已有 `@Operation(summary = "...")` / `@Parameter(description = "...")` 时，**不得**重复写同义 Javadoc。
3. **`【约定】` 禁止过期元信息**：不写 `@author`、`@date`、`@since`、`@version` 等由 Git 托管、极易过时的模板标签；不为显而易见的单参方法机械生成 `@param id id` / `@return result`。

---

## 2. 分层注释范围矩阵

| 代码位置 | 要求 | 必须写的内容 | 禁止/无需写的内容 |
|---|---|---|---|
| **`cat-common-*` SPI / 自动配置 / 工具类 / 过滤器** | **`【必写】`** | 类头说明职责、触发条件与使用限制；公开方法说明入参边界、返回值语义（含 `null` 含义）、线程安全与副作用 | 直观的私有小方法 |
| **`*Service` 接口** | **`【必写】`** | 类头一句话说明服务职责；对含**状态约束、缓存/外部副作用、权限保护或特殊异常**的方法写清契约 | 仅把方法名直译成中文的空洞注释 |
| **`*ServiceImpl` 实现类** | **`【按需】`** | 类头一句话说明；仅在复杂算法、锁/并发、缓存一致性、安全边界或历史兼容处用行内 `//` 说明 Why | 在 `@Override` 上重复复制接口 Javadoc |
| **`*Controller`** | **`【极简】`** | 类头一句话说明；接口和参数说明统一由 `@Tag` / `@Operation` / `@Parameter` 承载 | 与 `@Operation` 重复的 Javadoc |
| **`*DO` 实体类** | **`【必写】`** | 类头说明对应表名；非自明字段（状态码枚举含义、历史兼容字段、敏感字段提醒）写字段 Javadoc | `id`、`createTime`、`updateTime` 等完全自明字段 |
| **`*DTO` / `*VO`** | **`【极简】`** | 类头一句话说明；字段说明统一写在 `@Schema(description = "...")` | 与 `@Schema` 重复的字段 Javadoc |
| **`*Constants` / `*Enum` / `*Properties`** | **`【必写】`** | 每个常量、`CacheKey`（数据结构与 Key 模板）、枚举项、配置属性说明业务含义与单位/默认值 | 无 |
| **`*Mapper` / `*Convert`** | **`【极简】`** | 类头一句话说明；仅对非直观的自定义 SQL 或特殊 `@Mapping` 原因做说明 | 常规 CRUD 与直观字段映射 |
| **测试类（`*Test` / `*WebTest` / `*IT`）** | **`【约定】`** | 类头说明测试层级与覆盖重点；用例统一用 `@DisplayName("中文业务场景")` + `// given` / `// when` / `// then` | 与 `@DisplayName` 重复的 Javadoc |

---

## 3. 正反例对照

### 反例（重复与废话）

```java
/**
 * @author dev
 * @date 2026-12-10
 */
public class OrderVO {
    /**
     * 订单号
     */
    @Schema(description = "订单号")
    private String orderNo;
}

/**
 * 删除订单
 * @param orderId 订单id
 */
void delete(Integer orderId);
```

### 正例（高信号、无重复）

```java
/**
 * 订单视图对象
 */
@Data
@Schema(description = "订单视图对象")
public class OrderVO implements Serializable {
    @Schema(description = "订单号")
    private String orderNo;
}

/**
 * 删除订单（仅允许删除未支付状态订单；事务提交后同步清理订单详情缓存）
 */
void delete(Integer orderId);
```

```java
// 使用 and(...) 包裹 OR 条件，确保与 @TableLogic 的 deleted='0' 正确组合
wrapper.and(w -> w.like(EntityDO::getCode, keyword).or().like(EntityDO::getName, keyword));
```

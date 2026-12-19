package com.cat.simple.form.field.custom;

import com.cat.common.exception.BaseBusinessException;
import com.cat.simple.form.enums.DynamicFormLinkageActionType;
import com.cat.simple.form.field.AbstractCustomFieldHandler;
import com.cat.simple.form.field.FieldCompareUtils;
import com.cat.simple.form.field.FieldOperatorConstants;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.CustomActionContext;
import com.cat.simple.form.field.model.FieldDefaultValueContext;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 采购明细报价表自定义字段参考模板（{@code type = CUSTOM, customType = DEMO_PURCHASE_ITEMS}）
 * <p>
 * 作为「自定义复杂业务表格 + {@code /custom/action} 目录选品与服务端核价回调 + {@link BigDecimal} 防篡改重算 +
 * 汇总数值维度驱动表单联动与流程网关审批」的标准示范。
 */
@Component
public class DemoPurchaseItemsFieldHandler
        extends AbstractCustomFieldHandler<DemoPurchaseItemsFieldHandler.PurchaseItemsProps, Map<String, Object>> {

    public static final String CUSTOM_TYPE = "DEMO_PURCHASE_ITEMS";

    public static final String SUB_TOTAL_AMOUNT = "totalAmount";
    public static final String SUB_ITEM_COUNT = "itemCount";
    public static final String SUB_MAX_UNIT_PRICE = "maxUnitPrice";

    private static final String ACTION_SEARCH_CATALOG = "searchCatalog";
    private static final String ACTION_RECALCULATE = "recalculate";

    private static final Set<String> VALID_CURRENCIES = Set.of("CNY", "USD", "EUR");
    private static final BigDecimal ZERO_MONEY = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
    private static final BigDecimal ONE_DISCOUNT = BigDecimal.ONE.setScale(2, RoundingMode.HALF_UP);

    /**
     * 内置离线演示采购目录（8 项覆盖 4 大分类与多梯度价格，100% 离线可用）
     */
    private static final List<CatalogItem> DEMO_CATALOG = List.of(
            new CatalogItem("IT-LAPTOP-001", "商务轻薄笔记本 14寸", "IT设备", "i7 / 32G / 1T", "台",
                    new BigDecimal("6999.00"), "集采推荐"),
            new CatalogItem("IT-MONITOR-002", "4K IPS 护眼显示器 27寸", "IT设备", "27寸 / Type-C 90W", "台",
                    new BigDecimal("2199.00"), "热销"),
            new CatalogItem("IT-SERVER-003", "云服务器计算资源包（年）", "云资源", "8C16G / 200G SSD", "套",
                    new BigDecimal("4800.00"), "按年计费"),
            new CatalogItem("OF-CHAIR-004", "人体工学办公椅", "办公家具", "网布 / 可调腰托", "把",
                    new BigDecimal("1280.00"), "集采推荐"),
            new CatalogItem("OF-DESK-005", "电动升降办公桌", "办公家具", "1.4m × 0.7m", "张",
                    new BigDecimal("1899.00"), "常用"),
            new CatalogItem("OF-PAPER-006", "A4 复印纸（整箱）", "办公耗材", "80g / 5包/箱", "箱",
                    new BigDecimal("118.50"), "常规耗材"),
            new CatalogItem("SW-IDE-007", "研发工具企业授权（年）", "软件订阅", "全家桶单席位", "席",
                    new BigDecimal("1650.00"), "年度授权"),
            new CatalogItem("SV-TRAIN-008", "技术架构专项内训服务", "外部服务", "1天现场定制", "场",
                    new BigDecimal("12000.00"), "需总监审批")
    );

    private static final Map<String, CatalogItem> CATALOG_BY_SKU;

    static {
        Map<String, CatalogItem> map = new LinkedHashMap<>();
        for (CatalogItem item : DEMO_CATALOG) {
            map.put(item.skuCode(), item);
        }
        CATALOG_BY_SKU = Collections.unmodifiableMap(map);
    }

    @Override
    public String customType() {
        return CUSTOM_TYPE;
    }

    @Override
    public String label() {
        return "采购明细报价表（Demo）";
    }

    @Override
    public Map<String, Object> defaultProps() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("currency", "CNY");
        defaults.put("minRows", null);
        defaults.put("maxRows", 20);
        defaults.put("maxTotalAmount", null);
        defaults.put("allowCustomItem", true);
        defaults.put("allowDiscount", false);
        return defaults;
    }

    @Override
    public List<DynamicFormLinkageActionType> supportedLinkageActions() {
        return FieldOperatorConstants.COMMON_LINKAGE_ACTIONS;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(
                new ComparableDimension("", "整体值", FieldValueType.OBJECT, FieldOperatorConstants.EMPTY_ONLY_OPERATORS),
                new ComparableDimension(SUB_TOTAL_AMOUNT, "采购总金额", FieldValueType.NUMBER,
                        FieldOperatorConstants.NUMBER_DIMENSION_OPERATORS),
                new ComparableDimension(SUB_ITEM_COUNT, "明细行数", FieldValueType.NUMBER,
                        FieldOperatorConstants.NUMBER_DIMENSION_OPERATORS),
                new ComparableDimension(SUB_MAX_UNIT_PRICE, "最高单价", FieldValueType.NUMBER,
                        FieldOperatorConstants.NUMBER_DIMENSION_OPERATORS)
        );
    }

    @Override
    public PurchaseItemsProps parseProps(Object rawProps) {
        return parseProps(rawProps, label());
    }

    private PurchaseItemsProps parseProps(Object rawProps, String title) {
        if (rawProps != null && !(rawProps instanceof Map<?, ?>)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props 必须是对象");
        }
        Map<?, ?> map = (Map<?, ?>) rawProps;
        String currency = CustomOrgUserSupport.parseEnumProp(map, "currency", "CNY", VALID_CURRENCIES, title);
        Integer minRows = CustomOrgUserSupport.parseNullableIntProp(map, "minRows", title);
        Integer maxRows = CustomOrgUserSupport.parseNullableIntProp(map, "maxRows", title);
        if (map == null || !map.containsKey("maxRows")) {
            maxRows = 20;
        }
        BigDecimal maxTotalAmount = parseNullablePositiveDecimalProp(map, "maxTotalAmount", title);
        boolean allowCustomItem = CustomOrgUserSupport.parseBooleanProp(map, "allowCustomItem", true, title);
        boolean allowDiscount = CustomOrgUserSupport.parseBooleanProp(map, "allowDiscount", false, title);
        return new PurchaseItemsProps(currency, minRows, maxRows, maxTotalAmount, allowCustomItem, allowDiscount);
    }

    @Override
    public void validateDraftSchema(DynamicFormFieldVO field) {
        PurchaseItemsProps props = parseProps(field.getProps(), field.getTitle());
        if (props.minRows() != null && props.maxRows() != null && props.minRows() > props.maxRows()) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最少行数不能大于最多行数）");
        }
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        PurchaseItemsProps props = parseProps(field.getProps(), title);
        validateCountRange(title, props.minRows(), props.maxRows(), "明细行数");
    }

    @Override
    public Map<String, Object> normalizeValue(DynamicFormFieldDO field, Object rawValue) {
        String title = field == null ? label() : field.getTitle();
        PurchaseItemsProps props = parseProps(field == null ? null : field.getProps(), title);
        return normalizeAndRecalculate(title, rawValue, props.currency(), props.allowDiscount(), props.allowCustomItem());
    }

    @Override
    public boolean isEmpty(Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            return true;
        }
        Object items = map.get("items");
        return !(items instanceof Collection<?> col) || col.isEmpty();
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        PurchaseItemsProps props = parseProps(field.getProps(), title);
        Map<String, Object> normalized = normalizeAndRecalculate(
                title, value, props.currency(), props.allowDiscount(), props.allowCustomItem());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) normalized.get("items");

        if (items.isEmpty()) {
            if (ctx.required()) {
                throw new BaseBusinessException(title + " 必填，请至少添加 1 条采购明细");
            }
            return;
        }
        if (props.minRows() != null && items.size() < props.minRows()) {
            throw new BaseBusinessException(title + " 至少需要 " + props.minRows() + " 条采购明细");
        }
        if (props.maxRows() != null && items.size() > props.maxRows()) {
            throw new BaseBusinessException(title + " 最多允许 " + props.maxRows() + " 条采购明细");
        }

        BigDecimal totalAmount = (BigDecimal) normalized.get(SUB_TOTAL_AMOUNT);
        if (props.maxTotalAmount() != null && totalAmount.compareTo(props.maxTotalAmount()) > 0) {
            throw new BaseBusinessException(title + " 采购总金额(" + formatMoney(props.currency(), totalAmount)
                    + ")超出上限(" + formatMoney(props.currency(), props.maxTotalAmount()) + ")");
        }
    }

    @Override
    public void validateConditionValue(DynamicFormFieldVO field,
                                       String subKey,
                                       String operator,
                                       Object targetValue,
                                       String errorPrefix) {
        String op = operator == null ? "" : operator.trim().toUpperCase(Locale.ROOT);
        if (FieldOperatorConstants.NO_VALUE_OPERATORS.contains(op)) {
            return;
        }
        String normalizedSub = subKey == null ? "" : subKey.trim();
        if (SUB_TOTAL_AMOUNT.equals(normalizedSub)
                || SUB_ITEM_COUNT.equals(normalizedSub)
                || SUB_MAX_UNIT_PRICE.equals(normalizedSub)) {
            if (targetValue == null || FieldCompareUtils.tryParseBigDecimal(targetValue) == null) {
                throw new BaseBusinessException(errorPrefix + " 触发值必须是数字");
            }
        }
    }

    @Override
    public boolean compare(DynamicFormFieldDO field,
                           Object actual,
                           String subKey,
                           String operator,
                           Object expected) {
        String normalizedSub = subKey == null ? "" : subKey.trim();
        String op = operator == null ? "" : operator.trim().toUpperCase(Locale.ROOT);
        boolean empty = isEmpty(actual);

        if (normalizedSub.isEmpty()) {
            return switch (op) {
                case FieldOperatorConstants.EMPTY -> empty;
                case FieldOperatorConstants.NOT_EMPTY -> !empty;
                default -> false;
            };
        }

        // 空表时数值子维度提取为 null，避免空表误命中 totalAmount < 100
        BigDecimal metric = null;
        if (!empty && actual instanceof Map<?, ?> map) {
            if (SUB_TOTAL_AMOUNT.equals(normalizedSub)) {
                metric = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_TOTAL_AMOUNT));
            } else if (SUB_ITEM_COUNT.equals(normalizedSub)) {
                metric = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_ITEM_COUNT));
                if (metric == null && map.get("items") instanceof Collection<?> col) {
                    metric = BigDecimal.valueOf(col.size());
                }
            } else if (SUB_MAX_UNIT_PRICE.equals(normalizedSub)) {
                metric = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_MAX_UNIT_PRICE));
            }
        }
        return FieldCompareUtils.compareDecimal(metric, op, expected);
    }

    @Override
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        String title = field == null ? label() : field.getTitle();
        PurchaseItemsProps props = parseProps(field == null ? null : field.getProps(), title);
        return emptyPurchaseValue(props.currency());
    }

    @Override
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        String title = field == null ? label() : field.getTitle();
        PurchaseItemsProps props = parseProps(field == null ? null : field.getProps(), title);

        List<Object> results = new ArrayList<>(rawValues.size());
        for (Object raw : rawValues) {
            if (isEmpty(raw) || !(raw instanceof Map<?, ?> map)) {
                results.add(null);
                continue;
            }
            String currency = trimToNull(map.get("currency"));
            if (currency == null || !VALID_CURRENCIES.contains(currency.toUpperCase(Locale.ROOT))) {
                currency = props.currency();
            } else {
                currency = currency.toUpperCase(Locale.ROOT);
            }

            List<String> preview = new ArrayList<>();
            int itemCount = 0;
            int totalQuantity = 0;
            if (map.get("items") instanceof Collection<?> col) {
                itemCount = col.size();
                for (Object itemObj : col) {
                    if (itemObj instanceof Map<?, ?> row) {
                        String name = trimToNull(row.get("itemName"));
                        Integer qty = FieldCompareUtils.tryParseInt(row.get("quantity"));
                        if (qty != null) {
                            totalQuantity += qty;
                        }
                        if (name != null && preview.size() < 5) {
                            preview.add(name + " ×" + (qty == null ? 0 : qty));
                        }
                    }
                }
            }
            Integer storedCount = FieldCompareUtils.tryParseInt(map.get(SUB_ITEM_COUNT));
            if (storedCount != null && storedCount > 0) {
                itemCount = storedCount;
            }
            Integer storedQty = FieldCompareUtils.tryParseInt(map.get("totalQuantity"));
            if (storedQty != null && storedQty > 0) {
                totalQuantity = storedQty;
            }
            BigDecimal totalAmount = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_TOTAL_AMOUNT));
            if (totalAmount == null) {
                totalAmount = ZERO_MONEY;
            } else {
                totalAmount = totalAmount.setScale(2, RoundingMode.HALF_UP);
            }
            BigDecimal maxUnitPrice = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_MAX_UNIT_PRICE));
            if (maxUnitPrice == null) {
                maxUnitPrice = ZERO_MONEY;
            } else {
                maxUnitPrice = maxUnitPrice.setScale(2, RoundingMode.HALF_UP);
            }

            Map<String, Object> display = new LinkedHashMap<>();
            display.put("currency", currency);
            display.put("currencySymbol", currencySymbol(currency));
            display.put(SUB_ITEM_COUNT, itemCount);
            display.put("totalQuantity", totalQuantity);
            display.put(SUB_TOTAL_AMOUNT, totalAmount);
            display.put("formattedTotalAmount", formatMoney(currency, totalAmount));
            display.put(SUB_MAX_UNIT_PRICE, maxUnitPrice);
            display.put("itemsPreview", preview);
            results.add(display);
        }
        return results;
    }

    @Override
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        if (!(displayValue instanceof Map<?, ?> map)) {
            return null;
        }
        Integer itemCount = FieldCompareUtils.tryParseInt(map.get(SUB_ITEM_COUNT));
        Integer totalQuantity = FieldCompareUtils.tryParseInt(map.get("totalQuantity"));
        String formattedTotal = trimToNull(map.get("formattedTotalAmount"));
        if (itemCount == null || itemCount <= 0 || formattedTotal == null) {
            return null;
        }
        return "共 " + itemCount + " 项（总计 " + (totalQuantity == null ? 0 : totalQuantity) + " 件）· 合计 " + formattedTotal;
    }

    @Override
    public Object handleAction(String action, Map<String, Object> params, CustomActionContext ctx) {
        Map<String, Object> safeParams = params == null ? Collections.emptyMap() : params;
        if (ACTION_SEARCH_CATALOG.equalsIgnoreCase(action)) {
            String keyword = trimToNull(safeParams.get("keyword"));
            String category = trimToNull(safeParams.get("category"));
            Integer reqLimit = FieldCompareUtils.tryParseInt(safeParams.get("limit"));
            int limit = reqLimit == null ? 20 : Math.min(Math.max(reqLimit, 1), 50);

            List<Map<String, Object>> result = new ArrayList<>();
            for (CatalogItem item : DEMO_CATALOG) {
                if (category != null && !item.category().equalsIgnoreCase(category)) {
                    continue;
                }
                if (keyword != null && !matchesCatalog(item, keyword)) {
                    continue;
                }
                result.add(toCatalogMap(item));
                if (result.size() >= limit) {
                    break;
                }
            }
            return result;
        }
        if (ACTION_RECALCULATE.equalsIgnoreCase(action)) {
            String currency = CustomOrgUserSupport.parseEnumProp(safeParams, "currency", "CNY", VALID_CURRENCIES, label());
            boolean allowDiscount = CustomOrgUserSupport.parseBooleanProp(safeParams, "allowDiscount", false, label());
            boolean allowCustomItem = CustomOrgUserSupport.parseBooleanProp(safeParams, "allowCustomItem", true, label());
            return normalizeAndRecalculate(label(), safeParams, currency, allowDiscount, allowCustomItem);
        }
        return super.handleAction(action, params, ctx);
    }

    /**
     * 核心权威重算方法（同时服务提交期 {@link #normalizeValue}、{@link #validateValue} 与 {@code action=recalculate}）
     */
    private Map<String, Object> normalizeAndRecalculate(String title,
                                                        Object rawValue,
                                                        String currency,
                                                        boolean allowDiscount,
                                                        boolean allowCustomItem) {
        if (rawValue == null) {
            return emptyPurchaseValue(currency);
        }
        if (rawValue instanceof String s && !StringUtils.hasText(s)) {
            return emptyPurchaseValue(currency);
        }
        if (!(rawValue instanceof Map<?, ?> map)) {
            throw new BaseBusinessException(title + " 值格式错误，应为采购明细对象");
        }
        Object rawItems = map.get("items");
        if (rawItems == null) {
            return emptyPurchaseValue(currency);
        }
        if (!(rawItems instanceof Collection<?> col)) {
            throw new BaseBusinessException(title + " items 必须是数组");
        }
        if (col.isEmpty()) {
            return emptyPurchaseValue(currency);
        }

        List<Map<String, Object>> normalizedItems = new ArrayList<>(col.size());
        int totalQuantity = 0;
        BigDecimal totalAmount = ZERO_MONEY;
        BigDecimal maxUnitPrice = ZERO_MONEY;

        int rowIdx = 0;
        for (Object itemObj : col) {
            rowIdx++;
            if (!(itemObj instanceof Map<?, ?> row)) {
                throw new BaseBusinessException(title + " 第 " + rowIdx + " 行格式错误，必须是对象");
            }
            String skuCode = trimToNull(row.get("skuCode"));
            String itemName = trimToNull(row.get("itemName"));
            String spec = trimToNull(row.get("spec"));
            String unit = trimToNull(row.get("unit"));
            String remark = trimToNull(row.get("remark"));

            CatalogItem catalogHit = skuCode == null ? null : CATALOG_BY_SKU.get(skuCode.toUpperCase(Locale.ROOT));
            if (!allowCustomItem) {
                if (skuCode == null || catalogHit == null) {
                    throw new BaseBusinessException(title + " 第 " + rowIdx + " 行必须从标准采购目录中选择商品");
                }
            }

            BigDecimal unitPrice;
            if (!allowCustomItem) {
                // 严格目录模式：强制使用目录权威单价与商品基础信息防篡改
                skuCode = catalogHit.skuCode();
                itemName = catalogHit.itemName();
                if (spec == null) {
                    spec = catalogHit.spec();
                }
                if (unit == null) {
                    unit = catalogHit.unit();
                }
                unitPrice = catalogHit.unitPrice();
            } else {
                if (catalogHit != null) {
                    skuCode = catalogHit.skuCode();
                    if (itemName == null) {
                        itemName = catalogHit.itemName();
                    }
                    if (spec == null) {
                        spec = catalogHit.spec();
                    }
                    if (unit == null) {
                        unit = catalogHit.unit();
                    }
                }
                unitPrice = FieldCompareUtils.tryParseBigDecimal(row.get("unitPrice"));
                if (unitPrice == null && catalogHit != null) {
                    unitPrice = catalogHit.unitPrice();
                }
                if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
                    throw new BaseBusinessException(title + " 第 " + rowIdx + " 行单价必须是大于等于 0 的数字");
                }
                unitPrice = unitPrice.setScale(2, RoundingMode.HALF_UP);
            }

            if (itemName == null) {
                throw new BaseBusinessException(title + " 第 " + rowIdx + " 行商品名称不能为空");
            }
            if (itemName.length() > 64) {
                throw new BaseBusinessException(title + " 第 " + rowIdx + " 行商品名称长度不能超过 64 字符");
            }
            if (unit == null) {
                unit = "件";
            }

            Integer quantity = FieldCompareUtils.tryParseInt(row.get("quantity"));
            if (quantity == null || quantity < 1) {
                throw new BaseBusinessException(title + " 第 " + rowIdx + " 行数量必须是大于等于 1 的整数");
            }

            BigDecimal discountRate = ONE_DISCOUNT;
            if (allowDiscount) {
                Object rawDiscount = row.get("discountRate");
                if (rawDiscount != null && StringUtils.hasText(rawDiscount.toString())) {
                    BigDecimal parsedDiscount = FieldCompareUtils.tryParseBigDecimal(rawDiscount);
                    if (parsedDiscount == null
                            || parsedDiscount.compareTo(BigDecimal.ZERO) <= 0
                            || parsedDiscount.compareTo(BigDecimal.ONE) > 0) {
                        throw new BaseBusinessException(title + " 第 " + rowIdx + " 行折扣率必须在 (0, 1] 之间");
                    }
                    discountRate = parsedDiscount.setScale(2, RoundingMode.HALF_UP);
                }
            }

            BigDecimal subtotal = unitPrice
                    .multiply(BigDecimal.valueOf(quantity))
                    .multiply(discountRate)
                    .setScale(2, RoundingMode.HALF_UP);

            Map<String, Object> cleanRow = new LinkedHashMap<>();
            cleanRow.put("skuCode", skuCode);
            cleanRow.put("itemName", itemName);
            cleanRow.put("spec", spec);
            cleanRow.put("unit", unit);
            cleanRow.put("quantity", quantity);
            cleanRow.put("unitPrice", unitPrice);
            cleanRow.put("discountRate", discountRate);
            cleanRow.put("subtotal", subtotal);
            cleanRow.put("remark", remark);
            normalizedItems.add(cleanRow);

            totalQuantity += quantity;
            totalAmount = totalAmount.add(subtotal);
            if (unitPrice.compareTo(maxUnitPrice) > 0) {
                maxUnitPrice = unitPrice;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("currency", currency);
        result.put("items", normalizedItems);
        result.put(SUB_ITEM_COUNT, normalizedItems.size());
        result.put("totalQuantity", totalQuantity);
        result.put(SUB_TOTAL_AMOUNT, totalAmount.setScale(2, RoundingMode.HALF_UP));
        result.put(SUB_MAX_UNIT_PRICE, maxUnitPrice.setScale(2, RoundingMode.HALF_UP));
        return result;
    }

    private static Map<String, Object> emptyPurchaseValue(String currency) {
        Map<String, Object> empty = new LinkedHashMap<>();
        empty.put("currency", currency);
        empty.put("items", Collections.emptyList());
        empty.put(SUB_ITEM_COUNT, 0);
        empty.put("totalQuantity", 0);
        empty.put(SUB_TOTAL_AMOUNT, ZERO_MONEY);
        empty.put(SUB_MAX_UNIT_PRICE, ZERO_MONEY);
        return empty;
    }

    private static boolean matchesCatalog(CatalogItem item, String keyword) {
        String lower = keyword.toLowerCase(Locale.ROOT);
        return item.itemName().toLowerCase(Locale.ROOT).contains(lower)
                || item.skuCode().toLowerCase(Locale.ROOT).contains(lower)
                || item.category().toLowerCase(Locale.ROOT).contains(lower)
                || item.spec().toLowerCase(Locale.ROOT).contains(lower);
    }

    private static Map<String, Object> toCatalogMap(CatalogItem item) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("skuCode", item.skuCode());
        map.put("itemName", item.itemName());
        map.put("category", item.category());
        map.put("spec", item.spec());
        map.put("unit", item.unit());
        map.put("unitPrice", item.unitPrice());
        map.put("tag", item.tag());
        return map;
    }

    private static BigDecimal parseNullablePositiveDecimalProp(Map<?, ?> props, String key, String title) {
        if (props == null || !props.containsKey(key) || props.get(key) == null) {
            return null;
        }
        Object raw = props.get(key);
        if (raw instanceof String s && !StringUtils.hasText(s)) {
            return null;
        }
        BigDecimal parsed = FieldCompareUtils.tryParseBigDecimal(raw);
        if (parsed == null || parsed.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BaseBusinessException("字段 \"" + title + "\" props." + key + " 必须是大于 0 的数字");
        }
        return parsed.setScale(2, RoundingMode.HALF_UP);
    }

    private static String currencySymbol(String currency) {
        if (currency == null) {
            return "¥";
        }
        return switch (currency.toUpperCase(Locale.ROOT)) {
            case "USD" -> "$";
            case "EUR" -> "€";
            default -> "¥";
        };
    }

    private static String formatMoney(String currency, BigDecimal amount) {
        DecimalFormat df = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        return currencySymbol(currency) + df.format(amount == null ? ZERO_MONEY : amount);
    }

    private static String trimToNull(Object raw) {
        if (raw == null) {
            return null;
        }
        String str = raw.toString().trim();
        return str.isEmpty() ? null : str;
    }

    /**
     * 采购明细报价表扩展配置
     */
    public record PurchaseItemsProps(
            String currency,
            Integer minRows,
            Integer maxRows,
            BigDecimal maxTotalAmount,
            boolean allowCustomItem,
            boolean allowDiscount
    ) {
    }

    private record CatalogItem(
            String skuCode,
            String itemName,
            String category,
            String spec,
            String unit,
            BigDecimal unitPrice,
            String tag
    ) {
    }

}

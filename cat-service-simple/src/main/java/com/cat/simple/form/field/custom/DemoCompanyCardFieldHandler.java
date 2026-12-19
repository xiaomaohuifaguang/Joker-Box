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
import com.cat.simple.form.model.schema.DynamicFormOption;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 企业工商/信用查询卡片自定义字段参考模板（{@code type = CUSTOM, customType = DEMO_COMPANY_CARD}）
 * <p>
 * 作为「第三方接口包装回调 + 卡片式特殊样式渲染 + 快照落库 + 服务端二次核验防篡改 + 多维度风控条件」的标准示范。
 */
@Component
public class DemoCompanyCardFieldHandler
        extends AbstractCustomFieldHandler<DemoCompanyCardFieldHandler.CompanyCardProps, Map<String, Object>> {

    public static final String CUSTOM_TYPE = "DEMO_COMPANY_CARD";

    public static final String SUB_CREDIT_SCORE = "creditScore";
    public static final String SUB_RISK_LEVEL = "riskLevel";
    public static final String SUB_STATUS = "status";

    private static final String ACTION_SEARCH = "search";
    private static final String ACTION_DETAIL = "detail";

    private static final DateTimeFormatter VERIFIED_AT_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final Set<String> VALID_RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Set<String> VALID_STATUSES = Set.of("ACTIVE", "ABNORMAL", "REVOKED");

    private static final List<DynamicFormOption> RISK_LEVEL_OPTIONS = List.of(
            new DynamicFormOption().setLabel("低风险").setValue("LOW"),
            new DynamicFormOption().setLabel("中风险").setValue("MEDIUM"),
            new DynamicFormOption().setLabel("高风险").setValue("HIGH")
    );

    private static final List<DynamicFormOption> STATUS_OPTIONS = List.of(
            new DynamicFormOption().setLabel("存续").setValue("ACTIVE"),
            new DynamicFormOption().setLabel("经营异常").setValue("ABNORMAL"),
            new DynamicFormOption().setLabel("已注销").setValue("REVOKED")
    );

    /**
     * 内置离线演示企业档案目录（覆盖存续/异常/注销及高/中/低风险全态，100% 离线可用）
     */
    private static final List<CompanyArchive> DEMO_ARCHIVES = List.of(
            new CompanyArchive(
                    "91110108MA01DEMO01", "北京星辰智能科技有限公司", "林晓宇", "5000万元人民币", "2019-06-18",
                    "ACTIVE", 92, "LOW", List.of("高新技术企业", "纳税信用A级")
            ),
            new CompanyArchive(
                    "91310115MA02DEMO02", "上海云海数字供应链有限公司", "陈明远", "2000万元人民币", "2020-03-12",
                    "ACTIVE", 88, "LOW", List.of("专精特新", "ISO9001认证")
            ),
            new CompanyArchive(
                    "91440300MA03DEMO03", "深圳极光精密制造有限公司", "周志强", "1500万元人民币", "2018-11-05",
                    "ACTIVE", 71, "MEDIUM", List.of("存在合同纠纷提醒")
            ),
            new CompanyArchive(
                    "91330100MA04DEMO04", "杭州青木创意设计工作室", "苏婉清", "200万元人民币", "2022-08-21",
                    "ACTIVE", 79, "LOW", List.of("小微企业")
            ),
            new CompanyArchive(
                    "91510100MA05DEMO05", "成都恒泰商贸有限公司", "赵国华", "800万元人民币", "2016-04-09",
                    "ABNORMAL", 42, "HIGH", List.of("经营异常名录", "司法执行提醒")
            ),
            new CompanyArchive(
                    "91420100MA06DEMO06", "武汉远航物流服务有限公司", "钱立峰", "300万元人民币", "2015-01-17",
                    "REVOKED", 18, "HIGH", List.of("已注销", "历史失信记录")
            )
    );

    private static final Map<String, CompanyArchive> ARCHIVE_BY_CODE;

    static {
        Map<String, CompanyArchive> map = new LinkedHashMap<>();
        for (CompanyArchive archive : DEMO_ARCHIVES) {
            map.put(archive.creditCode(), archive);
        }
        ARCHIVE_BY_CODE = Collections.unmodifiableMap(map);
    }

    @Override
    public String customType() {
        return CUSTOM_TYPE;
    }

    @Override
    public String label() {
        return "企业信用查询卡片（Demo）";
    }

    @Override
    public Map<String, Object> defaultProps() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("allowManualInput", false);
        defaults.put("minCreditScore", null);
        defaults.put("blockRiskLevels", Collections.emptyList());
        defaults.put("showRiskTags", true);
        defaults.put("showRegisteredCapital", true);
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
                new ComparableDimension(SUB_CREDIT_SCORE, "信用评分", FieldValueType.NUMBER,
                        FieldOperatorConstants.NUMBER_DIMENSION_OPERATORS),
                new ComparableDimension(SUB_RISK_LEVEL, "风险等级", FieldValueType.STRING,
                        FieldOperatorConstants.ENUM_STRING_OPERATORS, RISK_LEVEL_OPTIONS),
                new ComparableDimension(SUB_STATUS, "经营状态", FieldValueType.STRING,
                        FieldOperatorConstants.ENUM_STRING_OPERATORS, STATUS_OPTIONS)
        );
    }

    @Override
    public CompanyCardProps parseProps(Object rawProps) {
        return parseProps(rawProps, label());
    }

    private CompanyCardProps parseProps(Object rawProps, String title) {
        if (rawProps != null && !(rawProps instanceof Map<?, ?>)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props 必须是对象");
        }
        Map<?, ?> map = (Map<?, ?>) rawProps;
        boolean allowManualInput = CustomOrgUserSupport.parseBooleanProp(map, "allowManualInput", false, title);
        Integer minCreditScore = CustomOrgUserSupport.parseNullableIntProp(map, "minCreditScore", title);
        List<String> blockRiskLevels = parseRiskLevelListProp(map, title);
        boolean showRiskTags = CustomOrgUserSupport.parseBooleanProp(map, "showRiskTags", true, title);
        boolean showRegisteredCapital = CustomOrgUserSupport.parseBooleanProp(map, "showRegisteredCapital", true, title);
        return new CompanyCardProps(allowManualInput, minCreditScore, blockRiskLevels, showRiskTags, showRegisteredCapital);
    }

    @Override
    public void validateDraftSchema(DynamicFormFieldVO field) {
        CompanyCardProps props = parseProps(field.getProps(), field.getTitle());
        if (props.minCreditScore() != null && (props.minCreditScore() < 0 || props.minCreditScore() > 100)) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最低信用分需在 0-100 之间）");
        }
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        CompanyCardProps props = parseProps(field.getProps(), title);
        if (props.minCreditScore() != null && (props.minCreditScore() < 0 || props.minCreditScore() > 100)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props.minCreditScore 需在 0-100 之间");
        }
    }

    @Override
    public Map<String, Object> normalizeValue(DynamicFormFieldDO field, Object rawValue) {
        String title = field == null ? label() : field.getTitle();
        CompanyCardProps props = parseProps(field == null ? null : field.getProps(), title);
        if (rawValue == null) {
            return null;
        }
        if (rawValue instanceof String s && !StringUtils.hasText(s)) {
            return null;
        }
        if (!(rawValue instanceof Map<?, ?> map)) {
            throw new BaseBusinessException(title + " 值格式错误，应为企业信息对象");
        }
        String creditCode = trimToNull(map.get("creditCode"));
        String companyName = trimToNull(map.get("companyName"));
        if (creditCode == null && companyName == null) {
            return null;
        }

        // 若提供了信用代码且命中权威目录，以权威档案覆写防篡改
        if (creditCode != null) {
            String upperCode = creditCode.toUpperCase(Locale.ROOT);
            CompanyArchive authoritative = ARCHIVE_BY_CODE.get(upperCode);
            if (authoritative != null) {
                String verifiedAt = trimToNull(map.get("verifiedAt"));
                if (verifiedAt == null) {
                    verifiedAt = LocalDateTime.now().format(VERIFIED_AT_FORMATTER);
                }
                return toStoredSnapshot(authoritative, verifiedAt);
            }
            if (!props.allowManualInput()) {
                throw new BaseBusinessException(title + " 对应的企业信用代码未通过核验: " + upperCode);
            }
        } else if (!props.allowManualInput()) {
            throw new BaseBusinessException(title + " 必须通过企业查询核验选择权威企业");
        }

        // 手填模式：强制归整 verified=false 且清除不可信评分/风险标签
        Map<String, Object> manual = new LinkedHashMap<>();
        manual.put("creditCode", creditCode == null ? null : creditCode.toUpperCase(Locale.ROOT));
        manual.put("companyName", companyName);
        manual.put("legalPerson", trimToNull(map.get("legalPerson")));
        manual.put("registeredCapital", trimToNull(map.get("registeredCapital")));
        manual.put("establishDate", trimToNull(map.get("establishDate")));
        manual.put("status", null);
        manual.put("creditScore", null);
        manual.put("riskLevel", null);
        manual.put("riskTags", Collections.emptyList());
        manual.put("verified", Boolean.FALSE);
        manual.put("verifiedAt", null);
        return manual;
    }

    @Override
    public boolean isEmpty(Object value) {
        if (!(value instanceof Map<?, ?> map) || map.isEmpty()) {
            return true;
        }
        return trimToNull(map.get("creditCode")) == null && trimToNull(map.get("companyName")) == null;
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        CompanyCardProps props = parseProps(field.getProps(), title);
        Map<String, Object> normalized = normalizeValue(field, value);
        if (normalized == null) {
            if (ctx.required()) {
                throw new BaseBusinessException(title + " 必填");
            }
            return;
        }

        String companyName = trimToNull(normalized.get("companyName"));
        if (companyName == null) {
            throw new BaseBusinessException(title + " 企业名称不能为空");
        }
        if (companyName.length() > 64) {
            throw new BaseBusinessException(title + " 企业名称长度不能超过 64 字符");
        }

        Integer creditScore = FieldCompareUtils.tryParseInt(normalized.get(SUB_CREDIT_SCORE));
        if (props.minCreditScore() != null) {
            if (creditScore == null) {
                throw new BaseBusinessException(
                        title + " 要求企业信用分不低于 " + props.minCreditScore() + "，请通过查询核验选择权威企业");
            }
            if (creditScore < props.minCreditScore()) {
                throw new BaseBusinessException(
                        title + " 企业信用分(" + creditScore + ")低于最低要求(" + props.minCreditScore() + ")");
            }
        }

        String riskLevel = trimToNull(normalized.get(SUB_RISK_LEVEL));
        if (riskLevel != null && props.blockRiskLevels().contains(riskLevel.toUpperCase(Locale.ROOT))) {
            throw new BaseBusinessException(title + " 不允许提交风险等级为「" + riskLevelLabel(riskLevel) + "」的企业");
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
        if (SUB_CREDIT_SCORE.equals(normalizedSub)) {
            if (targetValue == null || FieldCompareUtils.tryParseBigDecimal(targetValue) == null) {
                throw new BaseBusinessException(errorPrefix + " 信用评分条件触发值必须是数字");
            }
            return;
        }
        if (SUB_RISK_LEVEL.equals(normalizedSub) || SUB_STATUS.equals(normalizedSub)) {
            Set<String> allowed = SUB_RISK_LEVEL.equals(normalizedSub) ? VALID_RISK_LEVELS : VALID_STATUSES;
            Set<String> parsed = FieldCompareUtils.parseUpperStringSet(targetValue);
            if (parsed.isEmpty()) {
                throw new BaseBusinessException(errorPrefix + " 触发值不能为空");
            }
            if ((FieldOperatorConstants.EQ.equals(op) || FieldOperatorConstants.NE.equals(op)) && parsed.size() > 1) {
                throw new BaseBusinessException(errorPrefix + " " + op + " 条件仅支持单个枚举值");
            }
            for (String item : parsed) {
                if (!allowed.contains(item)) {
                    throw new BaseBusinessException(errorPrefix + " 包含无效的枚举值: " + item);
                }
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

        Map<?, ?> map = (!empty && actual instanceof Map<?, ?> m) ? m : Collections.emptyMap();
        if (SUB_CREDIT_SCORE.equals(normalizedSub)) {
            BigDecimal score = FieldCompareUtils.tryParseBigDecimal(map.get(SUB_CREDIT_SCORE));
            return FieldCompareUtils.compareDecimal(score, op, expected);
        }
        if (SUB_RISK_LEVEL.equals(normalizedSub)) {
            String risk = trimToNull(map.get(SUB_RISK_LEVEL));
            return FieldCompareUtils.compareUpperString(risk, op, expected);
        }
        if (SUB_STATUS.equals(normalizedSub)) {
            String status = trimToNull(map.get(SUB_STATUS));
            return FieldCompareUtils.compareUpperString(status, op, expected);
        }
        return false;
    }

    @Override
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        // 参考模板不提供默认值配置
        return null;
    }

    @Override
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        List<Object> results = new ArrayList<>(rawValues.size());
        for (Object raw : rawValues) {
            if (isEmpty(raw) || !(raw instanceof Map<?, ?> map)) {
                results.add(null);
                continue;
            }
            results.add(decorateDisplayMap(map));
        }
        return results;
    }

    @Override
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        Map<?, ?> source = displayValue instanceof Map<?, ?> dm
                ? dm
                : (rawValue instanceof Map<?, ?> rm ? rm : null);
        if (source == null) {
            return null;
        }
        String companyName = trimToNull(source.get("companyName"));
        if (companyName == null) {
            return null;
        }
        boolean verified = Boolean.TRUE.equals(source.get("verified"));
        Integer score = FieldCompareUtils.tryParseInt(source.get(SUB_CREDIT_SCORE));
        String riskLevel = trimToNull(source.get(SUB_RISK_LEVEL));
        if (verified && score != null && riskLevel != null) {
            return companyName + "（信用分 " + score + " · " + riskLevelLabel(riskLevel) + "）";
        }
        return companyName + "（手动录入）";
    }

    @Override
    public Object handleAction(String action, Map<String, Object> params, CustomActionContext ctx) {
        Map<String, Object> safeParams = params == null ? Collections.emptyMap() : params;
        if (ACTION_SEARCH.equalsIgnoreCase(action)) {
            String keyword = trimToNull(safeParams.get("keyword"));
            Integer reqLimit = FieldCompareUtils.tryParseInt(safeParams.get("limit"));
            int limit = reqLimit == null ? 10 : Math.min(Math.max(reqLimit, 1), 20);
            List<Map<String, Object>> result = new ArrayList<>();
            for (CompanyArchive archive : DEMO_ARCHIVES) {
                if (keyword == null || matchesKeyword(archive, keyword)) {
                    result.add(toSearchDisplay(archive));
                    if (result.size() >= limit) {
                        break;
                    }
                }
            }
            return result;
        }
        if (ACTION_DETAIL.equalsIgnoreCase(action)) {
            String creditCode = trimToNull(safeParams.get("creditCode"));
            if (creditCode == null) {
                throw new BaseBusinessException("查询企业档案时 creditCode 不能为空");
            }
            CompanyArchive archive = ARCHIVE_BY_CODE.get(creditCode.toUpperCase(Locale.ROOT));
            if (archive == null) {
                throw new BaseBusinessException("未查询到该统一社会信用代码对应的企业档案: " + creditCode);
            }
            String verifiedAt = LocalDateTime.now().format(VERIFIED_AT_FORMATTER);
            return decorateDisplayMap(toStoredSnapshot(archive, verifiedAt));
        }
        return super.handleAction(action, params, ctx);
    }

    private static boolean matchesKeyword(CompanyArchive archive, String keyword) {
        String lower = keyword.toLowerCase(Locale.ROOT);
        return archive.companyName().toLowerCase(Locale.ROOT).contains(lower)
                || archive.creditCode().toLowerCase(Locale.ROOT).contains(lower)
                || archive.legalPerson().toLowerCase(Locale.ROOT).contains(lower);
    }

    private static Map<String, Object> toStoredSnapshot(CompanyArchive archive, String verifiedAt) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("creditCode", archive.creditCode());
        snapshot.put("companyName", archive.companyName());
        snapshot.put("legalPerson", archive.legalPerson());
        snapshot.put("registeredCapital", archive.registeredCapital());
        snapshot.put("establishDate", archive.establishDate());
        snapshot.put("status", archive.status());
        snapshot.put("creditScore", archive.creditScore());
        snapshot.put("riskLevel", archive.riskLevel());
        snapshot.put("riskTags", archive.riskTags());
        snapshot.put("verified", Boolean.TRUE);
        snapshot.put("verifiedAt", verifiedAt);
        return snapshot;
    }

    private static Map<String, Object> toSearchDisplay(CompanyArchive archive) {
        Map<String, Object> item = decorateDisplayMap(toStoredSnapshot(archive, null));
        item.remove("verifiedAt");
        return item;
    }

    private static Map<String, Object> decorateDisplayMap(Map<?, ?> source) {
        Map<String, Object> display = new LinkedHashMap<>();
        display.put("creditCode", trimToNull(source.get("creditCode")));
        display.put("companyName", trimToNull(source.get("companyName")));
        display.put("legalPerson", trimToNull(source.get("legalPerson")));
        display.put("registeredCapital", trimToNull(source.get("registeredCapital")));
        display.put("establishDate", trimToNull(source.get("establishDate")));

        String status = trimToNull(source.get(SUB_STATUS));
        display.put("status", status);
        display.put("statusLabel", statusLabel(status));

        display.put("creditScore", FieldCompareUtils.tryParseInt(source.get(SUB_CREDIT_SCORE)));

        String riskLevel = trimToNull(source.get(SUB_RISK_LEVEL));
        display.put("riskLevel", riskLevel);
        display.put("riskLevelLabel", riskLevelLabel(riskLevel));
        display.put("riskTone", riskTone(riskLevel));

        Object rawTags = source.get("riskTags");
        display.put("riskTags", rawTags instanceof List<?> list ? list : Collections.emptyList());
        display.put("verified", Boolean.TRUE.equals(source.get("verified")));
        display.put("verifiedAt", trimToNull(source.get("verifiedAt")));
        return display;
    }

    private static List<String> parseRiskLevelListProp(Map<?, ?> props, String title) {
        if (props == null || !props.containsKey("blockRiskLevels") || props.get("blockRiskLevels") == null) {
            return Collections.emptyList();
        }
        Object raw = props.get("blockRiskLevels");
        if (!(raw instanceof Collection<?> col)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props.blockRiskLevels 必须是字符串数组");
        }
        Set<String> result = new LinkedHashSet<>();
        for (Object item : col) {
            if (item == null || !StringUtils.hasText(item.toString())) {
                continue;
            }
            String level = item.toString().trim().toUpperCase(Locale.ROOT);
            if (!VALID_RISK_LEVELS.contains(level)) {
                throw new BaseBusinessException("字段 \"" + title + "\" props.blockRiskLevels 包含无效值: " + level);
            }
            result.add(level);
        }
        return new ArrayList<>(result);
    }

    private static String statusLabel(String status) {
        if (status == null) {
            return "未核验";
        }
        return switch (status.toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> "存续";
            case "ABNORMAL" -> "经营异常";
            case "REVOKED" -> "已注销";
            default -> status;
        };
    }

    private static String riskLevelLabel(String riskLevel) {
        if (riskLevel == null) {
            return "未评估";
        }
        return switch (riskLevel.toUpperCase(Locale.ROOT)) {
            case "LOW" -> "低风险";
            case "MEDIUM" -> "中风险";
            case "HIGH" -> "高风险";
            default -> riskLevel;
        };
    }

    private static String riskTone(String riskLevel) {
        if (riskLevel == null) {
            return "neutral";
        }
        return switch (riskLevel.toUpperCase(Locale.ROOT)) {
            case "LOW" -> "success";
            case "MEDIUM" -> "warning";
            case "HIGH" -> "danger";
            default -> "neutral";
        };
    }

    private static String trimToNull(Object raw) {
        if (raw == null) {
            return null;
        }
        String str = raw.toString().trim();
        return str.isEmpty() ? null : str;
    }

    /**
     * 企业信用查询卡片扩展配置
     */
    public record CompanyCardProps(
            boolean allowManualInput,
            Integer minCreditScore,
            List<String> blockRiskLevels,
            boolean showRiskTags,
            boolean showRegisteredCapital
    ) {
    }

    private record CompanyArchive(
            String creditCode,
            String companyName,
            String legalPerson,
            String registeredCapital,
            String establishDate,
            String status,
            int creditScore,
            String riskLevel,
            List<String> riskTags
    ) {
    }

}

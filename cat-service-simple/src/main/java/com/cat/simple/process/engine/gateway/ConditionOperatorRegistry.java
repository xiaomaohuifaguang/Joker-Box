package com.cat.simple.process.engine.gateway;

import com.cat.common.exception.BaseBusinessException;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Map;
import java.util.Set;

/**
 * 网关条件 11 种标准运算符注册表
 * <p>
 * 保证 {@code EQ/NE}、{@code IN/NOT_IN}、{@code EMPTY/NOT_EMPTY} 严格互逆。
 * </p>
 */
@Component
public class ConditionOperatorRegistry {

    public static final String EQ = "EQ";
    public static final String NE = "NE";
    public static final String GT = "GT";
    public static final String GE = "GE";
    public static final String LT = "LT";
    public static final String LE = "LE";
    public static final String IN = "IN";
    public static final String NOT_IN = "NOT_IN";
    public static final String EMPTY = "EMPTY";
    public static final String NOT_EMPTY = "NOT_EMPTY";
    public static final String REGEX = "REGEX";

    /** 不需要目标比较值（value 可为空）的运算符集合 */
    public static final Set<String> NO_VALUE_OPERATORS = Set.of(EMPTY, NOT_EMPTY);

    /** 需要候选集合比较值的运算符集合 */
    public static final Set<String> COLLECTION_OPERATORS = Set.of(IN, NOT_IN);

    private static final Map<String, ConditionOperator> OPERATORS = Map.ofEntries(
            Map.entry(EQ, ConditionCompareSupport::semanticEquals),
            Map.entry(NE, (actual, expected) -> !ConditionCompareSupport.semanticEquals(actual, expected)),
            Map.entry(GT, (actual, expected) -> ConditionCompareSupport.compareRelational(actual, expected, ">", r -> r > 0)),
            Map.entry(GE, (actual, expected) -> ConditionCompareSupport.compareRelational(actual, expected, ">=", r -> r >= 0)),
            Map.entry(LT, (actual, expected) -> ConditionCompareSupport.compareRelational(actual, expected, "<", r -> r < 0)),
            Map.entry(LE, (actual, expected) -> ConditionCompareSupport.compareRelational(actual, expected, "<=", r -> r <= 0)),
            Map.entry(IN, ConditionCompareSupport::containsCandidate),
            Map.entry(NOT_IN, (actual, expected) -> !ConditionCompareSupport.containsCandidate(actual, expected)),
            Map.entry(EMPTY, (actual, expected) -> ConditionCompareSupport.isEmptyValue(actual)),
            Map.entry(NOT_EMPTY, (actual, expected) -> !ConditionCompareSupport.isEmptyValue(actual)),
            Map.entry(REGEX, ConditionCompareSupport::matchesRegex)
    );

    public boolean isSupported(String operatorCode) {
        return StringUtils.hasText(operatorCode) && OPERATORS.containsKey(operatorCode.trim().toUpperCase());
    }

    public ConditionOperator get(String operatorCode) {
        if (!StringUtils.hasText(operatorCode)) {
            throw new BaseBusinessException("网关条件运算符不能为空");
        }
        ConditionOperator operator = OPERATORS.get(operatorCode.trim().toUpperCase());
        if (operator == null) {
            throw new BaseBusinessException("不支持的网关条件运算符: " + operatorCode);
        }
        return operator;
    }

}

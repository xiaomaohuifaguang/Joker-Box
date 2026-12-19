package com.cat.simple.form.field;

import com.cat.simple.form.enums.DynamicFormLinkageActionType;

import java.util.List;
import java.util.Set;

/**
 * 动态表单字段条件运算符与联动动作通用常量
 */
public final class FieldOperatorConstants {

    public static final String CATEGORY_BASIC = "BASIC";
    public static final String CATEGORY_CUSTOM = "CUSTOM";

    public static final String EQ = "EQ";
    public static final String NE = "NE";
    public static final String GT = "GT";
    public static final String LT = "LT";
    public static final String GE = "GE";
    public static final String LE = "LE";
    public static final String IN = "IN";
    public static final String NOT_IN = "NOT_IN";
    public static final String EMPTY = "EMPTY";
    public static final String NOT_EMPTY = "NOT_EMPTY";
    public static final String REGEX = "REGEX";

    /** 组织树从属比较运算符（部门属于目标部门或其任意下级） */
    public static final String UNDER_ORG = "UNDER_ORG";
    /** 组织树非从属比较运算符（严格与 UNDER_ORG 互逆） */
    public static final String NOT_UNDER_ORG = "NOT_UNDER_ORG";
    /** 集合全包含运算符（实际集合包含目标集合全部元素） */
    public static final String CONTAINS_ALL = "CONTAINS_ALL";

    /** 历史 11 种标准条件运算符 */
    public static final List<String> LEGACY_STANDARD_OPERATORS = List.of(
            EQ, NE, GT, LT, GE, LE, IN, NOT_IN, EMPTY, NOT_EMPTY, REGEX
    );

    /** 不需要目标比较值的运算符集合 */
    public static final Set<String> NO_VALUE_OPERATORS = Set.of(EMPTY, NOT_EMPTY);

    /** 数值大小比较运算符集合 */
    public static final Set<String> NUMERIC_OPERATORS = Set.of(GT, LT, GE, LE);

    /** 集合类目标值运算符集合 */
    public static final Set<String> COLLECTION_OPERATORS = Set.of(
            IN, NOT_IN, UNDER_ORG, NOT_UNDER_ORG, CONTAINS_ALL
    );

    /** 部门 ID 列表维度支持的运算符 */
    public static final List<String> ORG_ID_LIST_OPERATORS = List.of(
            EQ, NE, IN, NOT_IN, UNDER_ORG, NOT_UNDER_ORG, EMPTY, NOT_EMPTY
    );

    /** 人员 ID 列表维度支持的运算符 */
    public static final List<String> USER_ID_LIST_OPERATORS = List.of(
            EQ, NE, IN, NOT_IN, CONTAINS_ALL, EMPTY, NOT_EMPTY
    );

    /** 仅判空运算符 */
    public static final List<String> EMPTY_ONLY_OPERATORS = List.of(EMPTY, NOT_EMPTY);

    /** 数值子维度标准比较运算符 */
    public static final List<String> NUMBER_DIMENSION_OPERATORS = List.of(
            EQ, NE, GT, GE, LT, LE, EMPTY, NOT_EMPTY
    );

    /** 字符串枚举子维度标准比较运算符 */
    public static final List<String> ENUM_STRING_OPERATORS = List.of(
            EQ, NE, IN, NOT_IN, EMPTY, NOT_EMPTY
    );

    /** 通用联动动作（不含 VALUE / SET_PATTERN / OPTION） */
    public static final List<DynamicFormLinkageActionType> COMMON_LINKAGE_ACTIONS = List.of(
            DynamicFormLinkageActionType.SHOW,
            DynamicFormLinkageActionType.HIDE,
            DynamicFormLinkageActionType.REQUIRED,
            DynamicFormLinkageActionType.DISABLED,
            DynamicFormLinkageActionType.ENABLED,
            DynamicFormLinkageActionType.SET_SPAN
    );

    /** 通用联动动作 + VALUE */
    public static final List<DynamicFormLinkageActionType> COMMON_AND_VALUE_ACTIONS = List.of(
            DynamicFormLinkageActionType.SHOW,
            DynamicFormLinkageActionType.HIDE,
            DynamicFormLinkageActionType.REQUIRED,
            DynamicFormLinkageActionType.DISABLED,
            DynamicFormLinkageActionType.ENABLED,
            DynamicFormLinkageActionType.SET_SPAN,
            DynamicFormLinkageActionType.VALUE
    );

    private FieldOperatorConstants() {
    }

}

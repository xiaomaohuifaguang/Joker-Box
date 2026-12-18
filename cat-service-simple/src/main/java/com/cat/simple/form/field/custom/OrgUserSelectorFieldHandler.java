package com.cat.simple.form.field.custom;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.field.AbstractCustomFieldHandler;
import com.cat.simple.form.field.FieldCompareUtils;
import com.cat.simple.form.field.FieldOperatorConstants;
import com.cat.simple.form.field.model.ComparableDimension;
import com.cat.simple.form.field.model.FieldDefaultValueContext;
import com.cat.simple.form.field.model.FieldValidationContext;
import com.cat.simple.form.field.model.FieldValueType;
import com.cat.simple.form.model.entity.DynamicFormFieldDO;
import com.cat.simple.form.model.vo.DynamicFormFieldVO;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.model.vo.OrgDisplayVO;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import com.cat.simple.system.service.OrgService;
import com.cat.simple.system.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 部门 + 人员联动选择器自定义字段（{@code type = CUSTOM, customType = ORG_USER_SELECTOR}）处理器
 * <p>
 * 固定存储双键数组结构：{@code {"orgIds": [10], "userIds": [101, 102]}}，
 * 支持整体判空与 {@code orgIds} / {@code userIds} 双子维度独立条件比较。
 */
@Component
@RequiredArgsConstructor
public class OrgUserSelectorFieldHandler extends AbstractCustomFieldHandler<OrgUserSelectorFieldHandler.OrgUserSelectorProps, Map<String, List<Integer>>> {

    public static final String CUSTOM_TYPE = "ORG_USER_SELECTOR";
    public static final String KEY_ORG_IDS = "orgIds";
    public static final String KEY_USER_IDS = "userIds";

    private static final String MODE_NONE = "NONE";
    private static final String MODE_STATIC = "STATIC";
    private static final String MODE_CURRENT_USER_AND_ORG = "CURRENT_USER_AND_ORG";
    private static final Set<String> VALID_DEFAULT_MODES = Set.of(MODE_NONE, MODE_STATIC, MODE_CURRENT_USER_AND_ORG);

    private final OrgService orgService;
    private final UserService userService;

    @Override
    public String customType() {
        return CUSTOM_TYPE;
    }

    @Override
    public String label() {
        return "部门人员联动选择器";
    }

    @Override
    public Map<String, Object> defaultProps() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("orgMultiple", false);
        defaults.put("orgMinCount", null);
        defaults.put("orgMaxCount", null);
        defaults.put("userMultiple", false);
        defaults.put("userMinCount", null);
        defaults.put("userMaxCount", null);
        defaults.put("includeSubOrg", true);
        defaults.put("rootOrgId", OrgConstants.ROOT_PARENT_ID);
        defaults.put("excludeVirtualRoot", true);
        defaults.put("requireBoth", true);
        defaults.put("autoClearUserOnOrgChange", true);
        defaults.put("validateRelation", true);
        defaults.put("defaultValueMode", MODE_NONE);
        return defaults;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(
                new ComparableDimension("", "整体值", FieldValueType.OBJECT, FieldOperatorConstants.EMPTY_ONLY_OPERATORS),
                new ComparableDimension(KEY_ORG_IDS, "所选部门", FieldValueType.ORG_ID_LIST, FieldOperatorConstants.ORG_ID_LIST_OPERATORS),
                new ComparableDimension(KEY_USER_IDS, "所选人员", FieldValueType.USER_ID_LIST, FieldOperatorConstants.USER_ID_LIST_OPERATORS)
        );
    }

    @Override
    public OrgUserSelectorProps parseProps(Object rawProps) {
        return parseProps(rawProps, label());
    }

    private OrgUserSelectorProps parseProps(Object rawProps, String title) {
        if (rawProps != null && !(rawProps instanceof Map<?, ?>)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props 必须是对象");
        }
        Map<?, ?> map = (Map<?, ?>) rawProps;
        boolean orgMultiple = CustomOrgUserSupport.parseBooleanProp(map, "orgMultiple", false, title);
        Integer orgMinCount = CustomOrgUserSupport.parseNullableIntProp(map, "orgMinCount", title);
        Integer orgMaxCount = CustomOrgUserSupport.parseNullableIntProp(map, "orgMaxCount", title);
        boolean userMultiple = CustomOrgUserSupport.parseBooleanProp(map, "userMultiple", false, title);
        Integer userMinCount = CustomOrgUserSupport.parseNullableIntProp(map, "userMinCount", title);
        Integer userMaxCount = CustomOrgUserSupport.parseNullableIntProp(map, "userMaxCount", title);
        boolean includeSubOrg = CustomOrgUserSupport.parseBooleanProp(map, "includeSubOrg", true, title);
        Object rootOrgId = CustomOrgUserSupport.parseRootOrgIdProp(map, title);
        boolean excludeVirtualRoot = CustomOrgUserSupport.parseBooleanProp(map, "excludeVirtualRoot", true, title);
        boolean requireBoth = CustomOrgUserSupport.parseBooleanProp(map, "requireBoth", true, title);
        boolean autoClearUserOnOrgChange = CustomOrgUserSupport.parseBooleanProp(map, "autoClearUserOnOrgChange", true, title);
        boolean validateRelation = CustomOrgUserSupport.parseBooleanProp(map, "validateRelation", true, title);
        String defaultValueMode = CustomOrgUserSupport.parseEnumProp(
                map, "defaultValueMode", MODE_NONE, VALID_DEFAULT_MODES, title);
        return new OrgUserSelectorProps(
                orgMultiple, orgMinCount, orgMaxCount,
                userMultiple, userMinCount, userMaxCount,
                includeSubOrg, rootOrgId, excludeVirtualRoot,
                requireBoth, autoClearUserOnOrgChange, validateRelation, defaultValueMode
        );
    }

    @Override
    public void validateDraftSchema(DynamicFormFieldVO field) {
        OrgUserSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (props.orgMinCount() != null && props.orgMaxCount() != null && props.orgMinCount() > props.orgMaxCount()) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（部门最少选择数不能大于最多选择数）");
        }
        if (props.userMinCount() != null && props.userMaxCount() != null && props.userMinCount() > props.userMaxCount()) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（人员最少选择数不能大于最多选择数）");
        }
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        OrgUserSelectorProps props = parseProps(field.getProps(), title);
        validateCountRange(title, props.orgMinCount(), props.orgMaxCount(), "选择部门数");
        validateCountRange(title, props.userMinCount(), props.userMaxCount(), "选择人数");
        if (MODE_STATIC.equals(props.defaultValueMode()) && field.getDefaultValue() != null) {
            Map<String, List<Integer>> dv = normalizeComposite("字段 \"" + title + "\" 默认值", field.getDefaultValue());
            List<Integer> orgIds = dv.get(KEY_ORG_IDS);
            List<Integer> userIds = dv.get(KEY_USER_IDS);
            if (!props.orgMultiple() && orgIds.size() > 1) {
                throw new BaseBusinessException("字段 \"" + title + "\" 部门单选模式默认值最多只能包含 1 个部门");
            }
            if (!props.userMultiple() && userIds.size() > 1) {
                throw new BaseBusinessException("字段 \"" + title + "\" 人员单选模式默认值最多只能包含 1 名人员");
            }
            if (props.excludeVirtualRoot() && orgIds.contains(OrgConstants.ROOT_PARENT_ID)) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值不允许包含虚拟根部门(-1)");
            }
        }
    }

    @Override
    public Map<String, List<Integer>> normalizeValue(DynamicFormFieldDO field, Object rawValue) {
        String title = field == null ? label() : field.getTitle();
        return normalizeComposite(title, rawValue);
    }

    @Override
    public boolean isEmpty(Object value) {
        Map<String, List<Integer>> parsed = safeExtractComposite(value);
        return parsed.get(KEY_ORG_IDS).isEmpty() && parsed.get(KEY_USER_IDS).isEmpty();
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        OrgUserSelectorProps props = parseProps(field.getProps(), title);
        Map<String, List<Integer>> composite = normalizeComposite(title, value);
        List<Integer> orgIds = composite.get(KEY_ORG_IDS);
        List<Integer> userIds = composite.get(KEY_USER_IDS);

        if (ctx.required()) {
            if (props.requireBoth()) {
                if (orgIds.isEmpty()) {
                    throw new BaseBusinessException(title + " 请选择部门");
                }
                if (userIds.isEmpty()) {
                    throw new BaseBusinessException(title + " 请选择人员");
                }
            } else if (orgIds.isEmpty() && userIds.isEmpty()) {
                throw new BaseBusinessException(title + " 必填");
            }
        }
        if (orgIds.isEmpty() && userIds.isEmpty()) {
            return;
        }

        // 1. 数量与单多选校验
        if (!props.orgMultiple()) {
            if (orgIds.size() > 1) {
                throw new BaseBusinessException(title + " 部门仅允许单选 1 项");
            }
        } else if (!orgIds.isEmpty()) {
            if (props.orgMinCount() != null && orgIds.size() < props.orgMinCount()) {
                throw new BaseBusinessException(title + " 至少选择 " + props.orgMinCount() + " 个部门");
            }
            if (props.orgMaxCount() != null && orgIds.size() > props.orgMaxCount()) {
                throw new BaseBusinessException(title + " 最多选择 " + props.orgMaxCount() + " 个部门");
            }
        }
        if (!props.userMultiple()) {
            if (userIds.size() > 1) {
                throw new BaseBusinessException(title + " 人员仅允许单选 1 项");
            }
        } else if (!userIds.isEmpty()) {
            if (props.userMinCount() != null && userIds.size() < props.userMinCount()) {
                throw new BaseBusinessException(title + " 至少选择 " + props.userMinCount() + " 名人员");
            }
            if (props.userMaxCount() != null && userIds.size() > props.userMaxCount()) {
                throw new BaseBusinessException(title + " 最多选择 " + props.userMaxCount() + " 名人员");
            }
        }

        // 2. 部门有效性校验
        if (!orgIds.isEmpty()) {
            if (props.excludeVirtualRoot() && orgIds.contains(OrgConstants.ROOT_PARENT_ID)) {
                throw new BaseBusinessException(title + " 不允许选择虚拟根部门");
            }
            OrgTreeVO orgTree = orgService.getOrgTree();
            CustomOrgUserSupport.OrgTreeIndex treeIndex = CustomOrgUserSupport.indexOrgTree(orgTree);
            Set<Integer> allowedRoots = CustomOrgUserSupport.resolveAllowedRootOrgIds(
                    props.rootOrgId(), props.excludeVirtualRoot(), ctx.loginUser(), treeIndex);
            for (Integer orgId : orgIds) {
                if (!treeIndex.nodeMap().containsKey(orgId)) {
                    throw new BaseBusinessException(title + " 包含不存在或已删除的部门: " + orgId);
                }
                if (allowedRoots != null && !CustomOrgUserSupport.isWithinRoots(orgId, allowedRoots, treeIndex.parentMap())) {
                    throw new BaseBusinessException(title + " 所选部门不在允许范围内: " + orgId);
                }
            }
        }

        // 3. 人员有效性及部门-人员归属关系校验
        if (!userIds.isEmpty()) {
            List<UserSelectorVO> activeUsers = userService.selectorInitByIds(userIds);
            Map<Integer, UserSelectorVO> activeMap = activeUsers.stream()
                    .filter(u -> u.getId() != null)
                    .collect(Collectors.toMap(UserSelectorVO::getId, Function.identity(), (a, b) -> a));
            for (Integer userId : userIds) {
                if (!activeMap.containsKey(userId)) {
                    throw new BaseBusinessException(title + " 包含不存在或已删除的人员: " + userId);
                }
            }
            if (props.validateRelation() && !orgIds.isEmpty()) {
                Set<Integer> allowedOrgScope = props.includeSubOrg()
                        ? new HashSet<>(orgService.listSubTreeOrgIds(orgIds))
                        : new HashSet<>(orgIds);
                for (Integer userId : userIds) {
                    UserSelectorVO user = activeMap.get(userId);
                    List<Integer> boundOrgs = user == null || user.getOrgIds() == null
                            ? Collections.emptyList()
                            : user.getOrgIds();
                    if (boundOrgs.stream().noneMatch(allowedOrgScope::contains)) {
                        throw new BaseBusinessException(title + " 所选人员(" + userId + ")不属于所选部门范围");
                    }
                }
            }
        }
    }

    @Override
    public void validateConditionValue(DynamicFormFieldVO field,
                                       String subKey,
                                       String operator,
                                       Object targetValue,
                                       String errorPrefix) {
        String normalizedSub = subKey == null ? "" : subKey.trim();
        if (KEY_ORG_IDS.equals(normalizedSub) || KEY_USER_IDS.equals(normalizedSub)) {
            CustomOrgUserSupport.validateIdListConditionValue(operator, targetValue, errorPrefix);
        }
    }

    @Override
    public boolean compare(DynamicFormFieldDO field,
                           Object actual,
                           String subKey,
                           String operator,
                           Object expected) {
        String normalizedSub = subKey == null ? "" : subKey.trim();
        String op = operator == null ? "" : operator.trim().toUpperCase();
        Map<String, List<Integer>> composite = safeExtractComposite(actual);

        if (normalizedSub.isEmpty()) {
            boolean empty = composite.get(KEY_ORG_IDS).isEmpty() && composite.get(KEY_USER_IDS).isEmpty();
            return switch (op) {
                case FieldOperatorConstants.EMPTY -> empty;
                case FieldOperatorConstants.NOT_EMPTY -> !empty;
                default -> false;
            };
        }
        if (KEY_ORG_IDS.equals(normalizedSub)) {
            OrgTreeVO orgTree = (FieldOperatorConstants.UNDER_ORG.equals(op)
                    || FieldOperatorConstants.NOT_UNDER_ORG.equals(op))
                    ? orgService.getOrgTree()
                    : null;
            return FieldCompareUtils.compareIdList(composite.get(KEY_ORG_IDS), op, expected, orgTree);
        }
        if (KEY_USER_IDS.equals(normalizedSub)) {
            return FieldCompareUtils.compareIdList(composite.get(KEY_USER_IDS), op, expected, null);
        }
        return false;
    }

    @Override
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        OrgUserSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (MODE_STATIC.equals(props.defaultValueMode())) {
            return safeExtractComposite(field.getDefaultValue());
        }
        if (MODE_CURRENT_USER_AND_ORG.equals(props.defaultValueMode())) {
            LoginUser loginUser = ctx == null ? null : ctx.loginUser();
            if (loginUser == null || loginUser.getUserId() == null) {
                return emptyComposite();
            }
            OrgTreeVO tree = ctx.orgTree() != null ? ctx.orgTree() : orgService.getOrgTree();
            CustomOrgUserSupport.OrgTreeIndex treeIndex = CustomOrgUserSupport.indexOrgTree(tree);
            List<Integer> orgIds = CustomOrgUserSupport.resolveCurrentUserDefaultOrgs(
                    props.orgMultiple(), props.orgMaxCount(), props.rootOrgId(),
                    props.excludeVirtualRoot(), loginUser, treeIndex);
            List<Integer> userIds = (orgIds.isEmpty() && props.validateRelation())
                    ? Collections.emptyList()
                    : List.of(loginUser.getUserId());
            return buildComposite(orgIds, userIds);
        }
        return emptyComposite();
    }

    @Override
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        Set<Integer> allOrgIds = new LinkedHashSet<>();
        Set<Integer> allUserIds = new LinkedHashSet<>();
        List<Map<String, List<Integer>>> parsedRows = new ArrayList<>(rawValues.size());
        for (Object raw : rawValues) {
            Map<String, List<Integer>> composite = safeExtractComposite(raw);
            parsedRows.add(composite);
            allOrgIds.addAll(composite.get(KEY_ORG_IDS));
            allUserIds.addAll(composite.get(KEY_USER_IDS));
        }

        Map<Integer, OrgDisplayVO> orgMap = allOrgIds.isEmpty()
                ? Collections.emptyMap()
                : orgService.selectorInitByIds(new ArrayList<>(allOrgIds)).stream()
                        .filter(o -> o.getId() != null)
                        .collect(Collectors.toMap(OrgDisplayVO::getId, Function.identity(), (a, b) -> a));
        Map<Integer, UserSelectorVO> userMap = allUserIds.isEmpty()
                ? Collections.emptyMap()
                : userService.selectorInitByIds(new ArrayList<>(allUserIds)).stream()
                        .filter(u -> u.getId() != null)
                        .collect(Collectors.toMap(UserSelectorVO::getId, Function.identity(), (a, b) -> a));

        List<Object> results = new ArrayList<>(rawValues.size());
        for (Map<String, List<Integer>> row : parsedRows) {
            List<Integer> orgIds = row.get(KEY_ORG_IDS);
            List<Integer> userIds = row.get(KEY_USER_IDS);
            if (orgIds.isEmpty() && userIds.isEmpty()) {
                results.add(null);
                continue;
            }
            List<OrgDisplayVO> orgs = new ArrayList<>(orgIds.size());
            for (Integer id : orgIds) {
                OrgDisplayVO item = orgMap.get(id);
                if (item != null) {
                    orgs.add(item);
                } else {
                    String fallback = "已删除部门(ID:" + id + ")";
                    orgs.add(new OrgDisplayVO()
                            .setId(id)
                            .setName(fallback)
                            .setFullPath(fallback)
                            .setDeleted(Boolean.TRUE));
                }
            }
            List<UserSelectorVO> users = new ArrayList<>(userIds.size());
            for (Integer id : userIds) {
                UserSelectorVO item = userMap.get(id);
                users.add(item != null ? item : CustomOrgUserSupport.deletedUserFallback(id));
            }
            Map<String, Object> display = new LinkedHashMap<>(4);
            display.put("orgs", orgs);
            display.put("users", users);
            results.add(display);
        }
        return results;
    }

    @Override
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        if (!(displayValue instanceof Map<?, ?> map)) {
            return null;
        }
        String orgSummary = joinOrgNames(map.get("orgs"));
        String userSummary = joinUserNames(map.get("users"));
        if (StringUtils.hasText(orgSummary) && StringUtils.hasText(userSummary)) {
            return orgSummary + " · " + userSummary;
        }
        if (StringUtils.hasText(orgSummary)) {
            return orgSummary;
        }
        return StringUtils.hasText(userSummary) ? userSummary : null;
    }

    private String joinOrgNames(Object rawOrgs) {
        if (!(rawOrgs instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof OrgDisplayVO org) {
                String text = StringUtils.hasText(org.getFullPath()) ? org.getFullPath() : org.getName();
                if (StringUtils.hasText(text)) {
                    parts.add(text);
                }
            }
        }
        return parts.isEmpty() ? null : String.join("、", parts);
    }

    private String joinUserNames(Object rawUsers) {
        if (!(rawUsers instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        List<String> parts = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof UserSelectorVO user) {
                String name = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
                if (StringUtils.hasText(name)) {
                    parts.add(name);
                }
            }
        }
        return parts.isEmpty() ? null : String.join("、", parts);
    }

    private static Map<String, List<Integer>> normalizeComposite(String title, Object rawValue) {
        if (rawValue == null) {
            return emptyComposite();
        }
        if (rawValue instanceof String s && !StringUtils.hasText(s)) {
            return emptyComposite();
        }
        if (!(rawValue instanceof Map<?, ?> map)) {
            throw new BaseBusinessException(title + " 值格式错误，应为包含 orgIds 和 userIds 的对象");
        }
        List<Integer> orgIds = CustomOrgUserSupport.normalizeStrictIntList(title + ".orgIds", map.get(KEY_ORG_IDS));
        List<Integer> userIds = CustomOrgUserSupport.normalizeStrictIntList(title + ".userIds", map.get(KEY_USER_IDS));
        return buildComposite(orgIds, userIds);
    }

    private static Map<String, List<Integer>> safeExtractComposite(Object rawValue) {
        if (!(rawValue instanceof Map<?, ?> map)) {
            return emptyComposite();
        }
        List<Integer> orgIds = FieldCompareUtils.parseIntList(map.get(KEY_ORG_IDS));
        List<Integer> userIds = FieldCompareUtils.parseIntList(map.get(KEY_USER_IDS));
        return buildComposite(orgIds, userIds);
    }

    private static Map<String, List<Integer>> emptyComposite() {
        return buildComposite(Collections.emptyList(), Collections.emptyList());
    }

    private static Map<String, List<Integer>> buildComposite(List<Integer> orgIds, List<Integer> userIds) {
        Map<String, List<Integer>> result = new LinkedHashMap<>(4);
        result.put(KEY_ORG_IDS, orgIds == null ? Collections.emptyList() : orgIds);
        result.put(KEY_USER_IDS, userIds == null ? Collections.emptyList() : userIds);
        return result;
    }

    /**
     * 部门+人员联动选择器扩展配置
     */
    public record OrgUserSelectorProps(
            boolean orgMultiple,
            Integer orgMinCount,
            Integer orgMaxCount,
            boolean userMultiple,
            Integer userMinCount,
            Integer userMaxCount,
            boolean includeSubOrg,
            Object rootOrgId,
            boolean excludeVirtualRoot,
            boolean requireBoth,
            boolean autoClearUserOnOrgChange,
            boolean validateRelation,
            String defaultValueMode
    ) {
    }

}

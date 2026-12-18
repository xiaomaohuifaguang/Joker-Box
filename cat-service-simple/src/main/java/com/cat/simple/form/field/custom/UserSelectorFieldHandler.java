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
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 人员选择器自定义字段（{@code type = CUSTOM, customType = USER_SELECTOR}）处理器
 */
@Component
@RequiredArgsConstructor
public class UserSelectorFieldHandler extends AbstractCustomFieldHandler<UserSelectorFieldHandler.UserSelectorProps, List<Integer>> {

    public static final String CUSTOM_TYPE = "USER_SELECTOR";

    private static final String SCOPE_ALL = "ALL";
    private static final String SCOPE_ORG = "ORG";
    private static final String SCOPE_ROLE = "ROLE";
    private static final String SCOPE_CURRENT_USER_ORG = "CURRENT_USER_ORG";
    private static final Set<String> VALID_SCOPE_TYPES = Set.of(SCOPE_ALL, SCOPE_ORG, SCOPE_ROLE, SCOPE_CURRENT_USER_ORG);

    private static final String MODE_NONE = "NONE";
    private static final String MODE_STATIC = "STATIC";
    private static final String MODE_CURRENT_USER = "CURRENT_USER";
    private static final Set<String> VALID_DEFAULT_MODES = Set.of(MODE_NONE, MODE_STATIC, MODE_CURRENT_USER);

    private final UserService userService;
    private final OrgService orgService;

    @Override
    public String customType() {
        return CUSTOM_TYPE;
    }

    @Override
    public String label() {
        return "人员选择器";
    }

    @Override
    public Map<String, Object> defaultProps() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("multiple", false);
        defaults.put("minCount", null);
        defaults.put("maxCount", null);
        defaults.put("scopeType", SCOPE_ALL);
        defaults.put("scopeIds", Collections.emptyList());
        defaults.put("includeSubOrg", true);
        defaults.put("defaultValueMode", MODE_NONE);
        defaults.put("showOrg", true);
        return defaults;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(new ComparableDimension(
                "",
                "所选人员",
                FieldValueType.USER_ID_LIST,
                FieldOperatorConstants.USER_ID_LIST_OPERATORS
        ));
    }

    @Override
    public UserSelectorProps parseProps(Object rawProps) {
        return parseProps(rawProps, "人员选择器");
    }

    private UserSelectorProps parseProps(Object rawProps, String title) {
        if (rawProps != null && !(rawProps instanceof Map<?, ?>)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props 必须是对象");
        }
        Map<?, ?> map = (Map<?, ?>) rawProps;
        boolean multiple = CustomOrgUserSupport.parseBooleanProp(map, "multiple", false, title);
        Integer minCount = CustomOrgUserSupport.parseNullableIntProp(map, "minCount", title);
        Integer maxCount = CustomOrgUserSupport.parseNullableIntProp(map, "maxCount", title);
        String scopeType = CustomOrgUserSupport.parseEnumProp(map, "scopeType", SCOPE_ALL, VALID_SCOPE_TYPES, title);
        List<Integer> scopeIds = map == null || !map.containsKey("scopeIds") || map.get("scopeIds") == null
                ? Collections.emptyList()
                : CustomOrgUserSupport.normalizeStrictIntList("字段 \"" + title + "\" props.scopeIds", map.get("scopeIds"));
        boolean includeSubOrg = CustomOrgUserSupport.parseBooleanProp(map, "includeSubOrg", true, title);
        String defaultValueMode = CustomOrgUserSupport.parseEnumProp(
                map, "defaultValueMode", MODE_NONE, VALID_DEFAULT_MODES, title);
        boolean showOrg = CustomOrgUserSupport.parseBooleanProp(map, "showOrg", true, title);
        return new UserSelectorProps(
                multiple, minCount, maxCount, scopeType, scopeIds, includeSubOrg, defaultValueMode, showOrg
        );
    }

    @Override
    public void validateDraftSchema(DynamicFormFieldVO field) {
        UserSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (props.minCount() != null && props.maxCount() != null && props.minCount() > props.maxCount()) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最少选择数不能大于最多选择数）");
        }
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        UserSelectorProps props = parseProps(field.getProps(), title);
        validateCountRange(title, props.minCount(), props.maxCount(), "选择人数");
        if ((SCOPE_ORG.equals(props.scopeType()) || SCOPE_ROLE.equals(props.scopeType()))
                && CollectionUtils.isEmpty(props.scopeIds())) {
            throw new BaseBusinessException("字段 \"" + title + "\" 限定范围时 props.scopeIds 不能为空");
        }
        if (MODE_STATIC.equals(props.defaultValueMode()) && field.getDefaultValue() != null) {
            List<Integer> defaultIds = CustomOrgUserSupport.normalizeStrictIntList("字段 \"" + title + "\" 默认值", field.getDefaultValue());
            if (!props.multiple() && defaultIds.size() > 1) {
                throw new BaseBusinessException("字段 \"" + title + "\" 单选模式默认值最多只能包含 1 名人员");
            }
        }
    }

    @Override
    public List<Integer> normalizeValue(DynamicFormFieldDO field, Object rawValue) {
        String title = field == null ? label() : field.getTitle();
        return CustomOrgUserSupport.normalizeStrictIntList(title, rawValue);
    }

    @Override
    public boolean isEmpty(Object value) {
        return FieldCompareUtils.parseIntList(value).isEmpty();
    }

    @Override
    public void validateValue(DynamicFormFieldDO field, Object value, FieldValidationContext ctx) {
        String title = field.getTitle();
        UserSelectorProps props = parseProps(field.getProps(), title);
        List<Integer> userIds = CustomOrgUserSupport.normalizeStrictIntList(title, value);
        if (ctx.required() && userIds.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (userIds.isEmpty()) {
            return;
        }
        if (!props.multiple()) {
            if (userIds.size() > 1) {
                throw new BaseBusinessException(title + " 仅允许单选 1 名人员");
            }
        } else {
            if (props.minCount() != null && userIds.size() < props.minCount()) {
                throw new BaseBusinessException(title + " 至少选择 " + props.minCount() + " 名人员");
            }
            if (props.maxCount() != null && userIds.size() > props.maxCount()) {
                throw new BaseBusinessException(title + " 最多选择 " + props.maxCount() + " 名人员");
            }
        }

        List<UserSelectorVO> activeUsers = userService.selectorInitByIds(userIds);
        Map<Integer, UserSelectorVO> activeMap = activeUsers.stream()
                .filter(u -> u.getId() != null)
                .collect(Collectors.toMap(UserSelectorVO::getId, Function.identity(), (a, b) -> a));
        for (Integer userId : userIds) {
            if (!activeMap.containsKey(userId)) {
                throw new BaseBusinessException(title + " 包含不存在或已删除的人员: " + userId);
            }
        }

        validateUsersInScope(title, props, userIds, activeMap, ctx.loginUser());
    }

    private void validateUsersInScope(String title,
                                      UserSelectorProps props,
                                      List<Integer> userIds,
                                      Map<Integer, UserSelectorVO> activeMap,
                                      LoginUser loginUser) {
        if (SCOPE_ALL.equals(props.scopeType())) {
            return;
        }
        if (SCOPE_ROLE.equals(props.scopeType())) {
            Set<Integer> allowedUserIds = userService.listUsersByRoleIds(props.scopeIds()).stream()
                    .map(UserSelectorVO::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            for (Integer userId : userIds) {
                if (!allowedUserIds.contains(userId)) {
                    throw new BaseBusinessException(title + " 所选人员不在限定角色范围内: " + userId);
                }
            }
            return;
        }
        Set<Integer> allowedOrgIds = resolveAllowedOrgScope(props, loginUser);
        for (Integer userId : userIds) {
            UserSelectorVO user = activeMap.get(userId);
            List<Integer> userOrgs = user == null || user.getOrgIds() == null ? Collections.emptyList() : user.getOrgIds();
            boolean matched = userOrgs.stream().anyMatch(allowedOrgIds::contains);
            if (!matched) {
                throw new BaseBusinessException(title + " 所选人员不在限定部门范围内: " + userId);
            }
        }
    }

    private Set<Integer> resolveAllowedOrgScope(UserSelectorProps props, LoginUser loginUser) {
        List<Integer> baseOrgIds;
        if (SCOPE_CURRENT_USER_ORG.equals(props.scopeType())) {
            baseOrgIds = loginUser == null || CollectionUtils.isEmpty(loginUser.getOrgIds())
                    ? Collections.emptyList()
                    : loginUser.getOrgIds().stream()
                            .filter(id -> id != null && !OrgConstants.ROOT_PARENT_ID.equals(id))
                            .distinct()
                            .toList();
        } else {
            baseOrgIds = props.scopeIds();
        }
        if (CollectionUtils.isEmpty(baseOrgIds)) {
            return Collections.emptySet();
        }
        List<Integer> expanded = props.includeSubOrg()
                ? orgService.listSubTreeOrgIds(baseOrgIds)
                : baseOrgIds;
        return new HashSet<>(expanded);
    }

    @Override
    public void validateConditionValue(DynamicFormFieldVO field,
                                       String subKey,
                                       String operator,
                                       Object targetValue,
                                       String errorPrefix) {
        CustomOrgUserSupport.validateIdListConditionValue(operator, targetValue, errorPrefix);
    }

    @Override
    public boolean compare(DynamicFormFieldDO field,
                           Object actual,
                           String subKey,
                           String operator,
                           Object expected) {
        List<Integer> actualIds = FieldCompareUtils.parseIntList(actual);
        return FieldCompareUtils.compareIdList(actualIds, operator, expected, null);
    }

    @Override
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        UserSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (MODE_STATIC.equals(props.defaultValueMode())) {
            return FieldCompareUtils.parseIntList(field.getDefaultValue());
        }
        if (MODE_CURRENT_USER.equals(props.defaultValueMode())) {
            LoginUser loginUser = ctx == null ? null : ctx.loginUser();
            if (loginUser == null || loginUser.getUserId() == null) {
                return Collections.emptyList();
            }
            Integer selfId = loginUser.getUserId();
            if (!isCurrentUserInScope(props, loginUser)) {
                return Collections.emptyList();
            }
            return List.of(selfId);
        }
        return Collections.emptyList();
    }

    private boolean isCurrentUserInScope(UserSelectorProps props, LoginUser loginUser) {
        if (SCOPE_ALL.equals(props.scopeType())) {
            return true;
        }
        if (SCOPE_ROLE.equals(props.scopeType())) {
            List<Integer> roles = loginUser.getRoleIds();
            return !CollectionUtils.isEmpty(roles) && roles.stream().anyMatch(props.scopeIds()::contains);
        }
        Set<Integer> allowedOrgIds = resolveAllowedOrgScope(props, loginUser);
        if (allowedOrgIds.isEmpty() || CollectionUtils.isEmpty(loginUser.getOrgIds())) {
            return false;
        }
        return loginUser.getOrgIds().stream().anyMatch(allowedOrgIds::contains);
    }

    @Override
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        Set<Integer> allUserIds = new LinkedHashSet<>();
        List<List<Integer>> parsedRows = new ArrayList<>(rawValues.size());
        for (Object raw : rawValues) {
            List<Integer> ids = FieldCompareUtils.parseIntList(raw);
            parsedRows.add(ids);
            allUserIds.addAll(ids);
        }
        Map<Integer, UserSelectorVO> activeMap = allUserIds.isEmpty()
                ? Collections.emptyMap()
                : userService.selectorInitByIds(new ArrayList<>(allUserIds)).stream()
                        .filter(u -> u.getId() != null)
                        .collect(Collectors.toMap(UserSelectorVO::getId, Function.identity(), (a, b) -> a));

        List<Object> results = new ArrayList<>(rawValues.size());
        for (List<Integer> ids : parsedRows) {
            if (ids.isEmpty()) {
                results.add(null);
                continue;
            }
            List<UserSelectorVO> rowDisplay = new ArrayList<>(ids.size());
            for (Integer id : ids) {
                UserSelectorVO item = activeMap.get(id);
                rowDisplay.add(item != null ? item : CustomOrgUserSupport.deletedUserFallback(id));
            }
            results.add(rowDisplay);
        }
        return results;
    }

    @Override
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        if (!(displayValue instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        List<String> names = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof UserSelectorVO user) {
                String name = StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername();
                if (StringUtils.hasText(name)) {
                    names.add(name);
                }
            }
        }
        return names.isEmpty() ? null : String.join("、", names);
    }

    /**
     * 人员选择器扩展配置
     */
    public record UserSelectorProps(
            boolean multiple,
            Integer minCount,
            Integer maxCount,
            String scopeType,
            List<Integer> scopeIds,
            boolean includeSubOrg,
            String defaultValueMode,
            boolean showOrg
    ) {
    }

}

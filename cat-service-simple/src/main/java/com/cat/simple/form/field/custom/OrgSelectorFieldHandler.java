package com.cat.simple.form.field.custom;

import com.cat.common.exception.BaseBusinessException;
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
import com.cat.simple.system.service.OrgService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 部门选择器自定义字段（{@code type = CUSTOM, customType = ORG_SELECTOR}）处理器
 */
@Component
@RequiredArgsConstructor
public class OrgSelectorFieldHandler extends AbstractCustomFieldHandler<OrgSelectorFieldHandler.OrgSelectorProps, List<Integer>> {

    public static final String CUSTOM_TYPE = "ORG_SELECTOR";

    private static final String MODE_NONE = "NONE";
    private static final String MODE_STATIC = "STATIC";
    private static final String MODE_CURRENT_USER_ORG = "CURRENT_USER_ORG";
    private static final Set<String> VALID_DEFAULT_MODES = Set.of(MODE_NONE, MODE_STATIC, MODE_CURRENT_USER_ORG);

    private final OrgService orgService;

    @Override
    public String customType() {
        return CUSTOM_TYPE;
    }

    @Override
    public String label() {
        return "部门选择器";
    }

    @Override
    public Map<String, Object> defaultProps() {
        Map<String, Object> defaults = new LinkedHashMap<>();
        defaults.put("multiple", false);
        defaults.put("minCount", null);
        defaults.put("maxCount", null);
        defaults.put("checkStrictly", true);
        defaults.put("rootOrgId", OrgConstants.ROOT_PARENT_ID);
        defaults.put("excludeVirtualRoot", true);
        defaults.put("showFullPath", true);
        defaults.put("defaultValueMode", MODE_NONE);
        return defaults;
    }

    @Override
    public List<ComparableDimension> comparableDimensions(DynamicFormFieldVO field) {
        return List.of(new ComparableDimension(
                "",
                "所选部门",
                FieldValueType.ORG_ID_LIST,
                FieldOperatorConstants.ORG_ID_LIST_OPERATORS
        ));
    }

    @Override
    public OrgSelectorProps parseProps(Object rawProps) {
        return parseProps(rawProps, "部门选择器");
    }

    private OrgSelectorProps parseProps(Object rawProps, String title) {
        if (rawProps != null && !(rawProps instanceof Map<?, ?>)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props 必须是对象");
        }
        Map<?, ?> map = (Map<?, ?>) rawProps;
        boolean multiple = CustomOrgUserSupport.parseBooleanProp(map, "multiple", false, title);
        Integer minCount = CustomOrgUserSupport.parseNullableIntProp(map, "minCount", title);
        Integer maxCount = CustomOrgUserSupport.parseNullableIntProp(map, "maxCount", title);
        boolean checkStrictly = CustomOrgUserSupport.parseBooleanProp(map, "checkStrictly", true, title);
        Object rootOrgId = CustomOrgUserSupport.parseRootOrgIdProp(map, title);
        boolean excludeVirtualRoot = CustomOrgUserSupport.parseBooleanProp(map, "excludeVirtualRoot", true, title);
        boolean showFullPath = CustomOrgUserSupport.parseBooleanProp(map, "showFullPath", true, title);
        String defaultValueMode = CustomOrgUserSupport.parseEnumProp(
                map, "defaultValueMode", MODE_NONE, VALID_DEFAULT_MODES, title);
        return new OrgSelectorProps(
                multiple, minCount, maxCount, checkStrictly,
                rootOrgId, excludeVirtualRoot, showFullPath, defaultValueMode
        );
    }

    @Override
    public void validateDraftSchema(DynamicFormFieldVO field) {
        OrgSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (props.minCount() != null && props.maxCount() != null && props.minCount() > props.maxCount()) {
            throw new BaseBusinessException("表单项校验失败: " + field.getTitle() + "（最少选择数不能大于最多选择数）");
        }
    }

    @Override
    public void validateDeploySchema(DynamicFormFieldVO field) {
        String title = field.getTitle();
        OrgSelectorProps props = parseProps(field.getProps(), title);
        validateCountRange(title, props.minCount(), props.maxCount(), "选择部门数");
        if (MODE_STATIC.equals(props.defaultValueMode()) && field.getDefaultValue() != null) {
            List<Integer> defaultIds = CustomOrgUserSupport.normalizeStrictIntList("字段 \"" + title + "\" 默认值", field.getDefaultValue());
            if (!props.multiple() && defaultIds.size() > 1) {
                throw new BaseBusinessException("字段 \"" + title + "\" 单选模式默认值最多只能包含 1 个部门");
            }
            if (props.excludeVirtualRoot() && defaultIds.contains(OrgConstants.ROOT_PARENT_ID)) {
                throw new BaseBusinessException("字段 \"" + title + "\" 默认值不允许包含虚拟根部门(-1)");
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
        OrgSelectorProps props = parseProps(field.getProps(), title);
        List<Integer> orgIds = CustomOrgUserSupport.normalizeStrictIntList(title, value);
        if (ctx.required() && orgIds.isEmpty()) {
            throw new BaseBusinessException(title + " 必填");
        }
        if (orgIds.isEmpty()) {
            return;
        }
        if (!props.multiple()) {
            if (orgIds.size() > 1) {
                throw new BaseBusinessException(title + " 仅允许单选 1 个部门");
            }
        } else {
            if (props.minCount() != null && orgIds.size() < props.minCount()) {
                throw new BaseBusinessException(title + " 至少选择 " + props.minCount() + " 个部门");
            }
            if (props.maxCount() != null && orgIds.size() > props.maxCount()) {
                throw new BaseBusinessException(title + " 最多选择 " + props.maxCount() + " 个部门");
            }
        }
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
            if (!props.checkStrictly() && !treeIndex.leafIds().contains(orgId)) {
                throw new BaseBusinessException(title + " 仅允许选择叶子部门: " + orgId);
            }
            if (allowedRoots != null && !CustomOrgUserSupport.isWithinRoots(orgId, allowedRoots, treeIndex.parentMap())) {
                throw new BaseBusinessException(title + " 所选部门不在允许范围内: " + orgId);
            }
        }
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
        OrgTreeVO orgTree = null;
        if (StringUtils.hasText(operator)) {
            String op = operator.trim().toUpperCase();
            if (FieldOperatorConstants.UNDER_ORG.equals(op) || FieldOperatorConstants.NOT_UNDER_ORG.equals(op)) {
                orgTree = orgService.getOrgTree();
            }
        }
        return FieldCompareUtils.compareIdList(actualIds, operator, expected, orgTree);
    }

    @Override
    public Object resolveDefaultValue(DynamicFormFieldVO field, FieldDefaultValueContext ctx) {
        OrgSelectorProps props = parseProps(field.getProps(), field.getTitle());
        if (MODE_STATIC.equals(props.defaultValueMode())) {
            return FieldCompareUtils.parseIntList(field.getDefaultValue());
        }
        if (MODE_CURRENT_USER_ORG.equals(props.defaultValueMode())) {
            OrgTreeVO tree = ctx != null && ctx.orgTree() != null ? ctx.orgTree() : orgService.getOrgTree();
            CustomOrgUserSupport.OrgTreeIndex treeIndex = CustomOrgUserSupport.indexOrgTree(tree);
            return CustomOrgUserSupport.resolveCurrentUserDefaultOrgs(
                    props.multiple(), props.maxCount(), props.rootOrgId(),
                    props.excludeVirtualRoot(), ctx == null ? null : ctx.loginUser(), treeIndex);
        }
        return Collections.emptyList();
    }

    @Override
    public List<Object> batchEnrichDisplay(DynamicFormFieldVO field, List<Object> rawValues) {
        if (CollectionUtils.isEmpty(rawValues)) {
            return Collections.emptyList();
        }
        Set<Integer> allOrgIds = new LinkedHashSet<>();
        List<List<Integer>> parsedRows = new ArrayList<>(rawValues.size());
        for (Object raw : rawValues) {
            List<Integer> ids = FieldCompareUtils.parseIntList(raw);
            parsedRows.add(ids);
            allOrgIds.addAll(ids);
        }
        Map<Integer, OrgDisplayVO> displayMap = allOrgIds.isEmpty()
                ? Collections.emptyMap()
                : orgService.selectorInitByIds(new ArrayList<>(allOrgIds)).stream()
                        .filter(o -> o.getId() != null)
                        .collect(Collectors.toMap(OrgDisplayVO::getId, Function.identity(), (a, b) -> a));

        List<Object> results = new ArrayList<>(rawValues.size());
        for (List<Integer> ids : parsedRows) {
            if (ids.isEmpty()) {
                results.add(null);
                continue;
            }
            List<OrgDisplayVO> rowDisplay = new ArrayList<>(ids.size());
            for (Integer id : ids) {
                OrgDisplayVO item = displayMap.get(id);
                if (item != null) {
                    rowDisplay.add(item);
                } else {
                    String fallback = "已删除部门(ID:" + id + ")";
                    rowDisplay.add(new OrgDisplayVO()
                            .setId(id)
                            .setName(fallback)
                            .setFullPath(fallback)
                            .setDeleted(Boolean.TRUE));
                }
            }
            results.add(rowDisplay);
        }
        return results;
    }

    @Override
    @SuppressWarnings("unchecked")
    public String formatSummary(DynamicFormFieldVO field, Object rawValue, Object displayValue) {
        if (!(displayValue instanceof List<?> list) || list.isEmpty()) {
            return null;
        }
        OrgSelectorProps props = parseProps(field == null ? null : field.getProps(),
                field == null ? label() : field.getTitle());
        List<String> parts = new ArrayList<>(list.size());
        for (Object item : list) {
            if (item instanceof OrgDisplayVO org) {
                String text = props.showFullPath() && StringUtils.hasText(org.getFullPath())
                        ? org.getFullPath()
                        : org.getName();
                if (StringUtils.hasText(text)) {
                    parts.add(text);
                }
            }
        }
        return parts.isEmpty() ? null : String.join("、", parts);
    }

    /**
     * 部门选择器扩展配置
     */
    public record OrgSelectorProps(
            boolean multiple,
            Integer minCount,
            Integer maxCount,
            boolean checkStrictly,
            Object rootOrgId,
            boolean excludeVirtualRoot,
            boolean showFullPath,
            String defaultValueMode
    ) {
    }

}

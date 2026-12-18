package com.cat.simple.form.field.custom;

import com.cat.common.exception.BaseBusinessException;
import com.cat.common.security.model.LoginUser;
import com.cat.simple.form.field.FieldCompareUtils;
import com.cat.simple.form.field.FieldOperatorConstants;
import com.cat.simple.system.constant.OrgConstants;
import com.cat.simple.system.model.vo.OrgTreeVO;
import com.cat.simple.system.model.vo.UserSelectorVO;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 组织机构与人员类自定义字段共享辅助工具
 */
final class CustomOrgUserSupport {

    static final String ROOT_ORG_CURRENT_USER = "CURRENT_USER_ORG";

    private CustomOrgUserSupport() {
    }

    /**
     * 严格解析整数 ID 列表（兼容单值、数组、清空态；包含非法非整数项时抛出明确业务异常）
     */
    static List<Integer> normalizeStrictIntList(String fieldTitle, Object rawValue) {
        if (rawValue == null) {
            return Collections.emptyList();
        }
        if (rawValue instanceof String s && !StringUtils.hasText(s)) {
            return Collections.emptyList();
        }
        Set<Integer> result = new LinkedHashSet<>();
        if (rawValue instanceof Collection<?> col) {
            for (Object item : col) {
                if (item == null || (item instanceof String s && !StringUtils.hasText(s))) {
                    continue;
                }
                Integer parsed = FieldCompareUtils.tryParseInt(item);
                if (parsed == null) {
                    throw new BaseBusinessException(fieldTitle + " 包含无效的整数 ID: " + item);
                }
                result.add(parsed);
            }
            return new ArrayList<>(result);
        }
        if (rawValue instanceof Object[] arr) {
            for (Object item : arr) {
                if (item == null || (item instanceof String s && !StringUtils.hasText(s))) {
                    continue;
                }
                Integer parsed = FieldCompareUtils.tryParseInt(item);
                if (parsed == null) {
                    throw new BaseBusinessException(fieldTitle + " 包含无效的整数 ID: " + item);
                }
                result.add(parsed);
            }
            return new ArrayList<>(result);
        }
        Integer single = FieldCompareUtils.tryParseInt(rawValue);
        if (single == null) {
            throw new BaseBusinessException(fieldTitle + " 值格式错误，应为整数 ID 数组");
        }
        return List.of(single);
    }

    /**
     * 校验 ID 列表维度的条件目标值格式
     */
    static void validateIdListConditionValue(String operator, Object targetValue, String errorPrefix) {
        String op = operator == null ? "" : operator.trim().toUpperCase();
        if (FieldOperatorConstants.NO_VALUE_OPERATORS.contains(op)) {
            return;
        }
        if (targetValue == null) {
            throw new BaseBusinessException(errorPrefix + " 触发值不能为空");
        }
        List<Integer> parsed = FieldCompareUtils.parseIntList(targetValue);
        if (parsed.isEmpty()) {
            throw new BaseBusinessException(errorPrefix + " 触发值必须是有效的整数 ID");
        }
        if ((FieldOperatorConstants.EQ.equals(op) || FieldOperatorConstants.NE.equals(op)) && parsed.size() > 1) {
            throw new BaseBusinessException(errorPrefix + " " + op + " 条件仅支持单个目标 ID");
        }
    }

    /**
     * 校验 props 中的布尔属性
     */
    static boolean parseBooleanProp(Map<?, ?> props, String key, boolean defaultVal, String title) {
        if (props == null || !props.containsKey(key) || props.get(key) == null) {
            return defaultVal;
        }
        Object val = props.get(key);
        if (val instanceof Boolean b) {
            return b;
        }
        throw new BaseBusinessException("字段 \"" + title + "\" props." + key + " 必须是 boolean");
    }

    /**
     * 校验 props 中的可选整数属性
     */
    static Integer parseNullableIntProp(Map<?, ?> props, String key, String title) {
        if (props == null || !props.containsKey(key) || props.get(key) == null) {
            return null;
        }
        Object val = props.get(key);
        if (val instanceof String s && !StringUtils.hasText(s)) {
            return null;
        }
        Integer parsed = FieldCompareUtils.tryParseInt(val);
        if (parsed == null) {
            throw new BaseBusinessException("字段 \"" + title + "\" props." + key + " 必须是整数");
        }
        return parsed;
    }

    /**
     * 校验 props 中的字符串枚举属性
     */
    static String parseEnumProp(Map<?, ?> props, String key, String defaultVal, Set<String> allowed, String title) {
        if (props == null || !props.containsKey(key) || props.get(key) == null) {
            return defaultVal;
        }
        String str = String.valueOf(props.get(key)).trim().toUpperCase();
        if (str.isEmpty()) {
            return defaultVal;
        }
        if (!allowed.contains(str)) {
            throw new BaseBusinessException("字段 \"" + title + "\" props." + key + " 取值无效: " + str);
        }
        return str;
    }

    /**
     * 校验并规范化 rootOrgId（允许 -1、整数或 "CURRENT_USER_ORG"）
     */
    static Object parseRootOrgIdProp(Map<?, ?> props, String title) {
        if (props == null || !props.containsKey("rootOrgId") || props.get("rootOrgId") == null) {
            return OrgConstants.ROOT_PARENT_ID;
        }
        Object raw = props.get("rootOrgId");
        if (raw instanceof String s) {
            String trimmed = s.trim();
            if (trimmed.isEmpty()) {
                return OrgConstants.ROOT_PARENT_ID;
            }
            if (ROOT_ORG_CURRENT_USER.equalsIgnoreCase(trimmed)) {
                return ROOT_ORG_CURRENT_USER;
            }
            Integer parsed = FieldCompareUtils.tryParseInt(trimmed);
            if (parsed != null) {
                return parsed;
            }
            throw new BaseBusinessException("字段 \"" + title + "\" props.rootOrgId 必须是整数或 CURRENT_USER_ORG");
        }
        Integer parsed = FieldCompareUtils.tryParseInt(raw);
        if (parsed == null) {
            throw new BaseBusinessException("字段 \"" + title + "\" props.rootOrgId 必须是整数或 CURRENT_USER_ORG");
        }
        return parsed;
    }

    /**
     * 解析当前生效的可选根部门集合（返回 {@code null} 表示全组织不限制；返回空集合表示用户无有效所属部门）
     */
    static Set<Integer> resolveAllowedRootOrgIds(Object rootOrgIdProp,
                                                 boolean excludeVirtualRoot,
                                                 LoginUser loginUser,
                                                 OrgTreeIndex treeIndex) {
        if (rootOrgIdProp == null || Objects.equals(OrgConstants.ROOT_PARENT_ID, rootOrgIdProp)) {
            return null;
        }
        if (ROOT_ORG_CURRENT_USER.equals(rootOrgIdProp)) {
            if (loginUser == null || CollectionUtils.isEmpty(loginUser.getOrgIds())) {
                return Collections.emptySet();
            }
            List<Integer> valid = loginUser.getOrgIds().stream()
                    .filter(Objects::nonNull)
                    .filter(id -> !excludeVirtualRoot || !OrgConstants.ROOT_PARENT_ID.equals(id))
                    .filter(id -> treeIndex.nodeMap.isEmpty() || treeIndex.nodeMap.containsKey(id))
                    .distinct()
                    .toList();
            return deduplicateAncestorRoots(valid, treeIndex.parentMap);
        }
        Integer specificRoot = FieldCompareUtils.tryParseInt(rootOrgIdProp);
        if (specificRoot == null || OrgConstants.ROOT_PARENT_ID.equals(specificRoot)) {
            return null;
        }
        return Set.of(specificRoot);
    }

    /**
     * 解析当前登录用户的默认所属部门列表（支持 excludeVirtualRoot、rootOrgId、单选/多选与 maxCount 截断）
     */
    static List<Integer> resolveCurrentUserDefaultOrgs(boolean multiple,
                                                       Integer maxCount,
                                                       Object rootOrgIdProp,
                                                       boolean excludeVirtualRoot,
                                                       LoginUser loginUser,
                                                       OrgTreeIndex treeIndex) {
        if (loginUser == null || CollectionUtils.isEmpty(loginUser.getOrgIds())) {
            return Collections.emptyList();
        }
        Set<Integer> allowedRoots = resolveAllowedRootOrgIds(rootOrgIdProp, excludeVirtualRoot, loginUser, treeIndex);
        List<Integer> filtered = new ArrayList<>();
        Set<Integer> seen = new LinkedHashSet<>();
        for (Integer orgId : loginUser.getOrgIds()) {
            if (orgId == null || !seen.add(orgId)) {
                continue;
            }
            if (excludeVirtualRoot && OrgConstants.ROOT_PARENT_ID.equals(orgId)) {
                continue;
            }
            if (!treeIndex.nodeMap.isEmpty() && !treeIndex.nodeMap.containsKey(orgId)) {
                continue;
            }
            if (allowedRoots != null && !isWithinRoots(orgId, allowedRoots, treeIndex.parentMap)) {
                continue;
            }
            filtered.add(orgId);
        }
        if (filtered.isEmpty()) {
            return Collections.emptyList();
        }
        if (!multiple) {
            return List.of(filtered.getFirst());
        }
        if (maxCount != null && maxCount > 0 && filtered.size() > maxCount) {
            return new ArrayList<>(filtered.subList(0, maxCount));
        }
        return filtered;
    }

    /**
     * 多根森林祖孙去重：若集合中同时存在祖先节点与子孙节点，仅保留最高祖先根
     */
    static Set<Integer> deduplicateAncestorRoots(Collection<Integer> rawRoots, Map<Integer, Integer> parentMap) {
        if (CollectionUtils.isEmpty(rawRoots)) {
            return Collections.emptySet();
        }
        Set<Integer> candidateSet = new LinkedHashSet<>();
        for (Integer id : rawRoots) {
            if (id != null) {
                candidateSet.add(id);
            }
        }
        Set<Integer> result = new LinkedHashSet<>();
        for (Integer id : candidateSet) {
            boolean hasAncestorInSet = false;
            Set<Integer> visited = new HashSet<>();
            Integer cursor = parentMap.get(id);
            while (cursor != null && visited.add(cursor)) {
                if (candidateSet.contains(cursor)) {
                    hasAncestorInSet = true;
                    break;
                }
                cursor = parentMap.get(cursor);
            }
            if (!hasAncestorInSet) {
                result.add(id);
            }
        }
        return result;
    }

    /**
     * 判断机构是否命中允许根集合或其任意子孙节点
     */
    static boolean isWithinRoots(Integer orgId, Set<Integer> allowedRoots, Map<Integer, Integer> parentMap) {
        if (orgId == null || CollectionUtils.isEmpty(allowedRoots)) {
            return false;
        }
        if (allowedRoots.contains(orgId)) {
            return true;
        }
        Set<Integer> visited = new HashSet<>();
        Integer cursor = parentMap.get(orgId);
        while (cursor != null && visited.add(cursor)) {
            if (allowedRoots.contains(cursor)) {
                return true;
            }
            cursor = parentMap.get(cursor);
        }
        return false;
    }

    /**
     * 构造已删除用户的兜底回显对象
     */
    static UserSelectorVO deletedUserFallback(Integer userId) {
        return new UserSelectorVO()
                .setId(userId)
                .setUsername("")
                .setNickname("已删除用户(ID:" + userId + ")")
                .setOrgIds(Collections.emptyList())
                .setOrgNames(Collections.emptyList())
                .setDeleted(Boolean.TRUE);
    }

    /**
     * 构建组织树内存索引（节点映射、父节点映射、叶子节点集合）
     */
    static OrgTreeIndex indexOrgTree(OrgTreeVO root) {
        Map<Integer, OrgTreeVO> nodeMap = new HashMap<>();
        Map<Integer, Integer> parentMap = new HashMap<>();
        Set<Integer> leafIds = new HashSet<>();
        if (root != null) {
            walkTree(root, nodeMap, parentMap, leafIds);
        }
        return new OrgTreeIndex(nodeMap, parentMap, leafIds);
    }

    private static void walkTree(OrgTreeVO node,
                                 Map<Integer, OrgTreeVO> nodeMap,
                                 Map<Integer, Integer> parentMap,
                                 Set<Integer> leafIds) {
        if (node == null || node.getId() == null) {
            return;
        }
        nodeMap.put(node.getId(), node);
        if (CollectionUtils.isEmpty(node.getChildren())) {
            leafIds.add(node.getId());
            return;
        }
        for (OrgTreeVO child : node.getChildren()) {
            if (child != null && child.getId() != null) {
                parentMap.put(child.getId(), node.getId());
                walkTree(child, nodeMap, parentMap, leafIds);
            }
        }
    }

    record OrgTreeIndex(
            Map<Integer, OrgTreeVO> nodeMap,
            Map<Integer, Integer> parentMap,
            Set<Integer> leafIds
    ) {
    }

}

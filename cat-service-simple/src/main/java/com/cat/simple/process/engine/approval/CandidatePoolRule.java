package com.cat.simple.process.engine.approval;

import com.cat.simple.process.enums.ExtensionElementEnum;
import com.cat.simple.process.mapper.handler.ProcessJsonCodec;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.ExtensionElement;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 统一选人策略组规则值对象（全流程 6 处选人池共用：组内规则取交集、组间取保序并集、顶层排除做人级差集）
 *
 * @param groups   策略组列表（组间 OR）
 * @param excludes 顶层平铺排除规则列表（条目间 OR 后对主体结果做人级集合差集，可省略）
 */
@Slf4j
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CandidatePoolRule(
        List<RuleGroup> groups,
        @JsonInclude(JsonInclude.Include.NON_EMPTY) List<RuleItem> excludes
) {

    public static final String TYPE_USER = "user";
    public static final String TYPE_ROLE = "role";
    public static final String TYPE_DEPT = "dept";
    public static final String TYPE_GROUP = "group";
    public static final Set<String> VALID_TYPES = Set.of(TYPE_USER, TYPE_ROLE, TYPE_DEPT, TYPE_GROUP);

    public static final int MAX_GROUPS = 20;
    public static final int MAX_RULES_PER_GROUP = 10;
    public static final int MAX_EXCLUDES = 20;
    public static final int PREVIEW_LIMIT = 50;

    public static final CandidatePoolRule EMPTY = new CandidatePoolRule(List.of(), List.of());

    private static final ObjectMapper STRICT_MAPPER = ProcessJsonCodec.MAPPER.copy()
            .configure(DeserializationFeature.ACCEPT_FLOAT_AS_INT, false);

    public CandidatePoolRule {
        groups = immutableCopy(groups);
        excludes = immutableCopy(excludes);
    }

    /**
     * 策略组（组内规则条目全交集 AND）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RuleGroup(List<RuleItem> rules) {
        public RuleGroup {
            rules = immutableCopy(rules);
        }
    }

    /**
     * 原子选人规则条目（单条内 {@code ids} 取并集 OR）
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RuleItem(String type, List<Integer> ids, Boolean includeSubDept) {
        public RuleItem {
            type = type == null ? null : type.trim();
            ids = immutableCopy(ids);
            includeSubDept = TYPE_DEPT.equals(type) && Boolean.TRUE.equals(includeSubDept) ? Boolean.TRUE : null;
        }

        public RuleItem(String type, List<Integer> ids) {
            this(type, ids, null);
        }

        @JsonIgnore
        public boolean isIncludeSubDept() {
            return TYPE_DEPT.equals(type) && Boolean.TRUE.equals(includeSubDept);
        }
    }

    @JsonIgnore
    public boolean isEmpty() {
        return groups.isEmpty();
    }

    /**
     * 策略组中是否包含角色或部门规则（用于顺序会签顺序提醒）
     */
    public boolean hasRoleOrDeptRule() {
        for (RuleGroup group : groups) {
            if (group == null) {
                continue;
            }
            for (RuleItem item : group.rules()) {
                if (item != null && (TYPE_ROLE.equals(item.type()) || TYPE_DEPT.equals(item.type()))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 校验策略组结构合法性（供发布强校验与预览接口同源复用，返回错误文案列表；空列表表示结构合法）
     */
    public List<String> validateStructure(String prefix) {
        List<String> errors = new ArrayList<>();
        if (groups.isEmpty()) {
            errors.add(prefix + "至少需要配置 1 个策略组");
            return errors;
        }
        if (groups.size() > MAX_GROUPS) {
            errors.add(prefix + "策略组数量不能超过 " + MAX_GROUPS + " 个");
        }
        for (int i = 0; i < groups.size(); i++) {
            RuleGroup group = groups.get(i);
            String groupLabel = prefix + "策略组 #" + (i + 1);
            if (group == null || group.rules().isEmpty()) {
                errors.add(groupLabel + "未配置任何规则");
                continue;
            }
            if (group.rules().size() > MAX_RULES_PER_GROUP) {
                errors.add(groupLabel + "内规则条目不能超过 " + MAX_RULES_PER_GROUP + " 条");
            }
            for (int j = 0; j < group.rules().size(); j++) {
                validateRuleItem(group.rules().get(j), groupLabel + "第 " + (j + 1) + " 条规则", errors);
            }
        }
        if (excludes.size() > MAX_EXCLUDES) {
            errors.add(prefix + "排除规则不能超过 " + MAX_EXCLUDES + " 条");
        }
        for (int i = 0; i < excludes.size(); i++) {
            validateRuleItem(excludes.get(i), prefix + "排除规则 #" + (i + 1), errors);
        }
        return errors;
    }

    private static void validateRuleItem(RuleItem item, String itemLabel, List<String> errors) {
        if (item == null || !StringUtils.hasText(item.type())) {
            errors.add(itemLabel + "缺少规则类型");
            return;
        }
        if (!VALID_TYPES.contains(item.type())) {
            errors.add(itemLabel + "类型不合法: " + item.type());
            return;
        }
        if (TYPE_GROUP.equals(item.type())) {
            errors.add(itemLabel + "暂未启用用户组功能，请改用用户、角色或部门");
            return;
        }
        if (item.ids().isEmpty()) {
            errors.add(itemLabel + "目标 ID 列表不能为空");
            return;
        }
        for (Integer id : item.ids()) {
            if (id == null || id <= 0) {
                errors.add(itemLabel + "目标 ID 必须为正整数");
                return;
            }
        }
    }

    public String toJson() {
        try {
            return ProcessJsonCodec.MAPPER.writeValueAsString(this);
        } catch (Exception e) {
            throw new IllegalStateException("序列化选人策略组失败", e);
        }
    }

    public static CandidatePoolRule fromJson(String json) {
        if (!StringUtils.hasText(json)) {
            return EMPTY;
        }
        try {
            CandidatePoolRule parsed = STRICT_MAPPER.readValue(json, CandidatePoolRule.class);
            return parsed == null ? EMPTY : parsed;
        } catch (Exception e) {
            log.warn("反序列化选人策略组 JSON 失败，已忽略: {}", e.getMessage());
            return EMPTY;
        }
    }

    /**
     * 宽松解析画布原始对象（供草稿编译阶段使用；非法或空时返回 {@code null}）
     */
    public static CandidatePoolRule fromRawLenient(Object raw) {
        if (raw == null) {
            return null;
        }
        try {
            CandidatePoolRule parsed = parseRawStrict(raw);
            return (parsed == null || parsed.isEmpty()) ? null : parsed;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /**
     * 严格解析画布原始对象（供发布强校验使用；格式错误或含非整数 ID 时抛出 {@link IllegalArgumentException}）
     */
    public static CandidatePoolRule parseRawStrict(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof CandidatePoolRule rule) {
            return rule;
        }
        if (raw instanceof String s) {
            if (!StringUtils.hasText(s)) {
                return null;
            }
            try {
                return STRICT_MAPPER.readValue(s, CandidatePoolRule.class);
            } catch (Exception e) {
                throw new IllegalArgumentException("选人策略组 JSON 格式不合法", e);
            }
        }
        if (raw instanceof Map<?, ?>) {
            return STRICT_MAPPER.convertValue(raw, CandidatePoolRule.class);
        }
        throw new IllegalArgumentException("选人策略组必须为 JSON 对象");
    }

    /**
     * 从任意 BPMN 元素扩展属性读取选人策略组
     */
    public static CandidatePoolRule readFrom(BaseElement element, ExtensionElementEnum ext) {
        if (element == null || ext == null
                || element.getExtensionElements() == null
                || element.getExtensionElements().isEmpty()) {
            return EMPTY;
        }
        List<ExtensionElement> list = element.getExtensionElements().get(ext.getCode());
        if (list == null || list.isEmpty()) {
            return EMPTY;
        }
        return fromJson(list.get(0).getElementText());
    }

    /**
     * 便捷工厂：构造仅含单条规则的策略组（主要用于测试与简洁构造）
     */
    public static CandidatePoolRule singleRule(String type, List<Integer> ids) {
        return new CandidatePoolRule(List.of(new RuleGroup(List.of(new RuleItem(type, ids)))), List.of());
    }

    public static CandidatePoolRule ofUsers(Integer... userIds) {
        return singleRule(TYPE_USER, userIds == null ? List.of() : List.of(userIds));
    }

    private static <T> List<T> immutableCopy(List<T> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return Collections.unmodifiableList(new ArrayList<>(source));
    }

}

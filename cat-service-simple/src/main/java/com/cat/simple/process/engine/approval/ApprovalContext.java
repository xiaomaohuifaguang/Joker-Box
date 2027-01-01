package com.cat.simple.process.engine.approval;

import com.cat.simple.process.constant.ProcessConstants;
import com.cat.simple.process.enums.ApprovalModeEnum;
import com.cat.simple.process.enums.AssigneeStrategyEnum;
import com.cat.simple.process.enums.BackReturnStrategyEnum;
import com.cat.simple.process.enums.ExtensionElementEnum;
import com.cat.simple.process.enums.MultiInstanceBackPolicyEnum;
import com.cat.simple.process.enums.ParallelBackPolicyEnum;
import com.cat.simple.process.enums.TaskAssigneeScopeEnum;
import org.flowable.bpmn.model.BaseElement;
import org.flowable.bpmn.model.ExtensionElement;
import org.flowable.bpmn.model.StartEvent;
import org.flowable.bpmn.model.UserTask;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static com.cat.simple.process.enums.ExtensionElementEnum.*;

/**
 * 审批上下文，封装从 {@link UserTask} 扩展元素 {@code <flowable:*>} 解析出的只读配置
 */
public record ApprovalContext(
        AssigneeStrategyEnum assigneeStrategy,
        ApprovalModeEnum approvalMode,
        String autoApproveIfSelf,
        List<String> candidateUsers,
        List<String> candidateRoles,
        List<String> candidateGroups,
        List<String> candidateDepts,
        BigDecimal passRate,
        BigDecimal randomCount,
        List<String> actionButtons,
        String backType,
        String backNodeId,
        String backAssigneePolicy,
        String backReturnStrategy,
        Boolean backGatewayGuard,
        Boolean backTargetAllowed,
        List<String> backCandidateNodeIds,
        String backMultiInstancePolicy,
        String backParallelPolicy,
        ActionScopeConfig transferConfig,
        ActionScopeConfig delegateConfig,
        ActionScopeConfig copyConfig,
        ActionScopeConfig addSignConfig,
        String chooseMultiPolicy
) {

    public ApprovalContext {
        transferConfig = transferConfig == null ? ActionScopeConfig.DEFAULT : transferConfig;
        delegateConfig = delegateConfig == null ? ActionScopeConfig.DEFAULT : delegateConfig;
        copyConfig = copyConfig == null ? ActionScopeConfig.DEFAULT : copyConfig;
        addSignConfig = addSignConfig == null ? ActionScopeConfig.DEFAULT : addSignConfig;
    }

    /**
     * 转办/委派/抄送/加签选人范围与独立候选池配置
     */
    public record ActionScopeConfig(
            String scope,
            List<String> users,
            List<String> roles,
            List<String> groups,
            List<String> depts
    ) {
        public ActionScopeConfig {
            users = users == null ? List.of() : users;
            roles = roles == null ? List.of() : roles;
            groups = groups == null ? List.of() : groups;
            depts = depts == null ? List.of() : depts;
        }

        public static final ActionScopeConfig DEFAULT =
                new ActionScopeConfig(null, List.of(), List.of(), List.of(), List.of());

        public TaskAssigneeScopeEnum resolvedScope() {
            return TaskAssigneeScopeEnum.orDefault(scope);
        }
    }

    /**
     * 开始节点（{@link StartEvent}）发起阶段手动抄送配置
     */
    public record StartCopyConfig(boolean allowCopy, ActionScopeConfig scopeConfig) {

        public static final StartCopyConfig DISABLED = new StartCopyConfig(false, ActionScopeConfig.DEFAULT);

        public StartCopyConfig {
            scopeConfig = scopeConfig == null ? ActionScopeConfig.DEFAULT : scopeConfig;
        }

        public static StartCopyConfig from(StartEvent startEvent) {
            if (startEvent == null
                    || startEvent.getExtensionElements() == null
                    || startEvent.getExtensionElements().isEmpty()) {
                return DISABLED;
            }
            Map<String, List<ExtensionElement>> map = startEvent.getExtensionElements();
            if (!Boolean.TRUE.equals(parseFlexibleBoolean(readText(map, ALLOW_COPY.getCode())))) {
                return DISABLED;
            }
            return new StartCopyConfig(true,
                    readScopeConfig(map, COPY_SCOPE, COPY_USERS, COPY_ROLES, COPY_GROUPS, COPY_DEPTS));
        }
    }

    /**
     * 19 参便利构造器（不含转办/委派/抄送/加签与多前置选人扩展字段）
     */
    public ApprovalContext(AssigneeStrategyEnum assigneeStrategy,
                           ApprovalModeEnum approvalMode,
                           String autoApproveIfSelf,
                           List<String> candidateUsers,
                           List<String> candidateRoles,
                           List<String> candidateGroups,
                           List<String> candidateDepts,
                           BigDecimal passRate,
                           BigDecimal randomCount,
                           List<String> actionButtons,
                           String backType,
                           String backNodeId,
                           String backAssigneePolicy,
                           String backReturnStrategy,
                           Boolean backGatewayGuard,
                           Boolean backTargetAllowed,
                           List<String> backCandidateNodeIds,
                           String backMultiInstancePolicy,
                           String backParallelPolicy) {
        this(assigneeStrategy, approvalMode, autoApproveIfSelf, candidateUsers, candidateRoles, candidateGroups, candidateDepts,
                passRate, randomCount, actionButtons, backType, backNodeId, backAssigneePolicy,
                backReturnStrategy, backGatewayGuard, backTargetAllowed, backCandidateNodeIds,
                backMultiInstancePolicy, backParallelPolicy,
                ActionScopeConfig.DEFAULT, ActionScopeConfig.DEFAULT, ActionScopeConfig.DEFAULT,
                ActionScopeConfig.DEFAULT, null);
    }

    /**
     * 13 参便利构造器（退回增强与动作范围扩展字段使用默认行为）
     */
    public ApprovalContext(AssigneeStrategyEnum assigneeStrategy,
                           ApprovalModeEnum approvalMode,
                           String autoApproveIfSelf,
                           List<String> candidateUsers,
                           List<String> candidateRoles,
                           List<String> candidateGroups,
                           List<String> candidateDepts,
                           BigDecimal passRate,
                           BigDecimal randomCount,
                           List<String> actionButtons,
                           String backType,
                           String backNodeId,
                           String backAssigneePolicy) {
        this(assigneeStrategy, approvalMode, autoApproveIfSelf, candidateUsers, candidateRoles, candidateGroups, candidateDepts,
                passRate, randomCount, actionButtons, backType, backNodeId, backAssigneePolicy,
                null, null, null, List.of(), null, null,
                ActionScopeConfig.DEFAULT, ActionScopeConfig.DEFAULT, ActionScopeConfig.DEFAULT,
                ActionScopeConfig.DEFAULT, null);
    }

    /**
     * 从 {@link UserTask} 的扩展元素中解析审批上下文；非审批节点或组合非法返回 {@code null}
     */
    public static ApprovalContext from(UserTask userTask) {
        if (userTask == null) {
            return null;
        }
        Map<String, List<ExtensionElement>> map = userTask.getExtensionElements();
        if (map == null || map.isEmpty()) {
            return null;
        }
        AssigneeStrategyEnum strategy = AssigneeStrategyEnum.of(readText(map, ASSIGNEE_STRATEGY.getCode()));
        ApprovalModeEnum mode = ApprovalModeEnum.of(readText(map, APPROVAL_MODE.getCode()));
        if (strategy == null || mode == null || !strategy.supports(mode)) {
            return null;
        }
        return new ApprovalContext(
                strategy,
                mode,
                readText(map, AUTO_APPROVE_IF_SELF.getCode()),
                splitCsv(readText(map, CANDIDATE_USERS.getCode())),
                splitCsv(readText(map, CANDIDATE_ROLES.getCode())),
                splitCsv(readText(map, CANDIDATE_GROUPS.getCode())),
                splitCsv(readText(map, CANDIDATE_DEPTS.getCode())),
                parseDecimalOrDefault(readText(map, PASS_RATE.getCode()), BigDecimal.ONE),
                parseDecimalOrDefault(readText(map, RANDOM_COUNT.getCode()), BigDecimal.ONE),
                splitCsv(readText(map, ACTION_BUTTONS.getCode())),
                readText(map, BACK_TYPE.getCode()),
                readText(map, BACK_NODE_ID.getCode()),
                readText(map, BACK_ASSIGNEE_POLICY.getCode()),
                readText(map, BACK_RETURN_STRATEGY.getCode()),
                parseFlexibleBoolean(readText(map, BACK_GATEWAY_GUARD.getCode())),
                parseFlexibleBoolean(readText(map, BACK_TARGET_ALLOWED.getCode())),
                splitCsv(readText(map, BACK_CANDIDATE_NODE_IDS.getCode())),
                readText(map, BACK_MULTI_INSTANCE_POLICY.getCode()),
                readText(map, BACK_PARALLEL_POLICY.getCode()),
                readScopeConfig(map, TRANSFER_SCOPE, TRANSFER_USERS, TRANSFER_ROLES, TRANSFER_GROUPS, TRANSFER_DEPTS),
                readScopeConfig(map, DELEGATE_SCOPE, DELEGATE_USERS, DELEGATE_ROLES, DELEGATE_GROUPS, DELEGATE_DEPTS),
                readScopeConfig(map, COPY_SCOPE, COPY_USERS, COPY_ROLES, COPY_GROUPS, COPY_DEPTS),
                readScopeConfig(map, ADD_SIGN_SCOPE, ADD_SIGN_USERS, ADD_SIGN_ROLES, ADD_SIGN_GROUPS, ADD_SIGN_DEPTS),
                readText(map, CHOOSE_MULTI_POLICY.getCode())
        );
    }

    /**
     * 从任意 BPMN 元素扩展属性中读取逗号分隔列表（供自动抄送节点等读取配置）
     */
    public static List<String> readExtensionCsv(BaseElement element, ExtensionElementEnum ext) {
        if (element == null || ext == null
                || element.getExtensionElements() == null
                || element.getExtensionElements().isEmpty()) {
            return List.of();
        }
        return splitCsv(readText(element.getExtensionElements(), ext.getCode()));
    }

    private static ActionScopeConfig readScopeConfig(Map<String, List<ExtensionElement>> map,
                                                     ExtensionElementEnum scopeExt,
                                                     ExtensionElementEnum usersExt,
                                                     ExtensionElementEnum rolesExt,
                                                     ExtensionElementEnum groupsExt,
                                                     ExtensionElementEnum deptsExt) {
        return new ActionScopeConfig(
                readText(map, scopeExt.getCode()),
                splitCsv(readText(map, usersExt.getCode())),
                splitCsv(readText(map, rolesExt.getCode())),
                splitCsv(readText(map, groupsExt.getCode())),
                splitCsv(readText(map, deptsExt.getCode()))
        );
    }

    public boolean isMultiInstance() {
        return approvalMode != null && approvalMode.isMultiInstance();
    }

    public boolean isSequential() {
        return approvalMode == ApprovalModeEnum.SEQUENTIAL_COUNTERSIGN;
    }

    public boolean isCountersign() {
        return approvalMode != null && approvalMode.isCountersign();
    }

    public boolean isOrSign() {
        return approvalMode != null && approvalMode.isOrSign();
    }

    public boolean isClaim() {
        return approvalMode == ApprovalModeEnum.CLAIM;
    }

    public boolean isChoose() {
        return assigneeStrategy == AssigneeStrategyEnum.PREV_CHOOSE;
    }

    public boolean isChooseMultiple() {
        return isChoose() && isMultiInstance();
    }

    public boolean isRandom() {
        return assigneeStrategy == AssigneeStrategyEnum.RANDOM;
    }

    public boolean isApplicantSelf() {
        return assigneeStrategy == AssigneeStrategyEnum.APPLICANT_SELF;
    }

    public boolean supportsPassRate() {
        return approvalMode != null && approvalMode.supportsPassRate();
    }

    /**
     * 解析多前置审批人指定聚合策略（默认 {@code last}，仅多人模式支持 {@code union}）
     */
    public String resolvedChooseMultiPolicy() {
        if (isMultiInstance() && ProcessConstants.CHOOSE_MULTI_UNION.equalsIgnoreCase(chooseMultiPolicy)) {
            return ProcessConstants.CHOOSE_MULTI_UNION;
        }
        return ProcessConstants.CHOOSE_MULTI_LAST;
    }

    public boolean isChooseMultiUnion() {
        return isChoose() && ProcessConstants.CHOOSE_MULTI_UNION.equals(resolvedChooseMultiPolicy());
    }

    /**
     * 当前节点按办理模式支持的加签方式列表（单人/认领：before/after；多实例：before/after/parallel）
     */
    public List<String> allowedAddSignTypes() {
        return isMultiInstance()
                ? List.of(ProcessConstants.ADD_SIGN_BEFORE, ProcessConstants.ADD_SIGN_AFTER, ProcessConstants.ADD_SIGN_PARALLEL)
                : List.of(ProcessConstants.ADD_SIGN_BEFORE, ProcessConstants.ADD_SIGN_AFTER);
    }

    /**
     * 是否开启申请人自审自动通过
     */
    public boolean isAutoApproveIfSelfEnabled() {
        return "1".equals(autoApproveIfSelf) || "true".equalsIgnoreCase(autoApproveIfSelf);
    }

    /**
     * 是否允许作为被退回目标（默认 {@code true}；{@code false} 表示不可逆节点）
     */
    public boolean isBackTargetAllowed() {
        return !Boolean.FALSE.equals(backTargetAllowed);
    }

    /**
     * 解析重提后流转策略（缺省为 {@link BackReturnStrategyEnum#NORMAL}）
     */
    public BackReturnStrategyEnum resolvedBackReturnStrategy() {
        BackReturnStrategyEnum parsed = BackReturnStrategyEnum.of(backReturnStrategy);
        return parsed == null ? BackReturnStrategyEnum.NORMAL : parsed;
    }

    /**
     * 是否开启直返网关防绕过（仅直返/动态选择模式下生效，默认 {@code true}）
     */
    public boolean isBackGatewayGuardEnabled() {
        BackReturnStrategyEnum strategy = resolvedBackReturnStrategy();
        if (strategy == BackReturnStrategyEnum.NORMAL) {
            return false;
        }
        return !Boolean.FALSE.equals(backGatewayGuard);
    }

    /**
     * 解析会签退回重审粒度（缺省为 {@link MultiInstanceBackPolicyEnum#RE_APPROVE_ALL}）
     */
    public MultiInstanceBackPolicyEnum resolvedBackMultiInstancePolicy() {
        MultiInstanceBackPolicyEnum parsed = MultiInstanceBackPolicyEnum.of(backMultiInstancePolicy);
        return parsed == null ? MultiInstanceBackPolicyEnum.RE_APPROVE_ALL : parsed;
    }

    /**
     * 解析并行分支退回粒度（缺省为 {@link ParallelBackPolicyEnum#COLLAPSE_ALL}）
     */
    public ParallelBackPolicyEnum resolvedBackParallelPolicy() {
        ParallelBackPolicyEnum parsed = ParallelBackPolicyEnum.of(backParallelPolicy);
        return parsed == null ? ParallelBackPolicyEnum.COLLAPSE_ALL : parsed;
    }

    private static String readText(Map<String, List<ExtensionElement>> map, String name) {
        List<ExtensionElement> list = map.get(name);
        if (list == null || list.isEmpty()) {
            return null;
        }
        return list.get(0).getElementText();
    }

    private static List<String> splitCsv(String csv) {
        if (csv == null || csv.isBlank() || "null".equals(csv)) {
            return List.of();
        }
        return Arrays.stream(csv.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
    }

    private static BigDecimal parseDecimalOrDefault(String text, BigDecimal defaultValue) {
        if (text == null || text.isBlank()) {
            return defaultValue;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    /**
     * 兼容 {@code true/false} 与 {@code 1/0} 的布尔解析；空值返回 {@code null}
     */
    public static Boolean parseFlexibleBoolean(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Boolean b) {
            return b;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
            return null;
        }
        if ("true".equalsIgnoreCase(text) || "1".equals(text)) {
            return Boolean.TRUE;
        }
        if ("false".equalsIgnoreCase(text) || "0".equals(text)) {
            return Boolean.FALSE;
        }
        return null;
    }

}
